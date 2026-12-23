package lab.bank;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.concurrent.*;
import static lab.bank.Models.*;
@Service
public class LabService {
    private final LabParent parent; private final LabChild child; private final JdbcTemplate db; private final TransferService transfer;
    public LabService(LabParent parent,LabChild child,JdbcTemplate db,TransferService transfer){this.parent=parent;this.child=child;this.db=db;this.transfer=transfer;}
    public Map<String,Object> propagation(String mode){
        UUID token=UUID.randomUUID(); String outcome="COMMITTED";
        if(mode.equals("FLAGS")){
            var result=parent.flags();
            result.put("SUPPORTS outside",child.supports());result.put("NEVER outside",child.never());
            try{child.mandatory();result.put("MANDATORY outside","unexpected");}catch(org.springframework.transaction.IllegalTransactionStateException e){result.put("MANDATORY outside","rejected");}
            return result;
        }
        try{switch(mode){case "REQUIRED"->parent.required(token);case "NESTED"->parent.nested(token);case "REQUIRES_NEW"->parent.independent(token);default->throw new BankException("Unknown propagation mode");}}
        catch(org.springframework.transaction.UnexpectedRollbackException e){outcome="UnexpectedRollbackException";}
        catch(BankException e){if(!mode.equals("REQUIRES_NEW"))throw e;outcome="PARENT_ROLLED_BACK";}
        return Map.of("mode",mode,"outcome",outcome,"committedRows",db.queryForList("SELECT label FROM lab_probe WHERE token=? ORDER BY id",String.class,token));
    }
    public List<Map<String,Object>> concurrent(ConcurrentRequest r){
        var start=new CountDownLatch(1);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            Callable<Map<String,Object>> job=()->{
                start.await(); UUID id=UUID.randomUUID();
                try{transfer.move(new MoveRequest(r.sourceId(),r.targetId(),r.amount(),"Concurrent demo",id,false),"TRANSFER");return Map.of("requestId",id,"result","COMMITTED");}
                catch(BankException e){return Map.of("requestId",id,"result","ROLLED_BACK","reason",e.getMessage());}
            };
            var a=pool.submit(job);var b=pool.submit(job);start.countDown();
            return List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS));
        }catch(Exception e){throw new BankException("Concurrent experiment failed: "+e.getClass().getSimpleName());}
    }
}
