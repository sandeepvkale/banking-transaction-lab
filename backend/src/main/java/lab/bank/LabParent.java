package lab.bank;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.util.*;
@Service
public class LabParent {
    private final LabChild child;
    public LabParent(LabChild child){this.child=child;}
    @Transactional
    public void required(UUID t){
        child.mark(t,"parent-before");
        try{child.required(t);}catch(BankException ignored){}
        child.mark(t,"parent-after");
        // Even though caught, child marked shared transaction rollback-only.
        // UnexpectedRollbackException is raised by spring at outer commit.
    }
    @Transactional
    public void nested(UUID t){
        child.mark(t,"parent-before");
        try{child.nested(t);}catch(BankException ignored){}
        child.mark(t,"parent-after");
        // Savepoint allows parent to commit. NESTED child does not commit independently.
    }
    @Transactional
    public void independent(UUID t){
        child.mark(t,"parent-before");
        child.independent(t);
        throw new BankException("parent fails"); // Only independent child row survives.
    }
    @Transactional
    public Map<String,Object> flags(){
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("SUPPORTS inside",child.supports());
        result.put("MANDATORY inside",child.mandatory());
        result.put("NOT_SUPPORTED inside",child.notSupported());
        try{child.never();result.put("NEVER inside","unexpected");}
        catch(org.springframework.transaction.IllegalTransactionStateException ex){result.put("NEVER inside","rejected");}
        return result;
    }
}
