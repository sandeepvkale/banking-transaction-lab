package lab.bank;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import java.util.concurrent.*;

@Service
public class IsolationLab {
    private final JdbcTemplate db;
    private final PlatformTransactionManager manager;
    public IsolationLab(JdbcTemplate db,PlatformTransactionManager manager){this.db=db;this.manager=manager;}
    private TransactionTemplate tx(int isolation){var t=new TransactionTemplate(manager);t.setIsolationLevel(isolation);t.setTimeout(10);return t;}
    // Dedicated probe row, synchronized per JVM to prevent overlap between lab runs.
    // Two physical connections. Not a simulation of isolation; actual PostgreSQL reads.
    public synchronized Map<String,Object> run(String level) {
        int iso=switch(level){
            case "READ_UNCOMMITTED" -> TransactionDefinition.ISOLATION_READ_UNCOMMITTED;
            case "READ_COMMITTED" -> TransactionDefinition.ISOLATION_READ_COMMITTED;
            case "REPEATABLE_READ" -> TransactionDefinition.ISOLATION_REPEATABLE_READ;
            case "SERIALIZABLE" -> TransactionDefinition.ISOLATION_SERIALIZABLE;
            case "DEFAULT" -> TransactionDefinition.ISOLATION_DEFAULT;
            default -> throw new BankException("Unknown isolation level");
        };
        db.update("DELETE FROM isolation_probe WHERE id<>1");
        db.update("UPDATE isolation_probe SET value=100 WHERE id=1");
        try(var executor=Executors.newVirtualThreadPerTaskExecutor()){
            return tx(iso).execute(status->{
                int first=read(), firstCount=count();
                var written=new CountDownLatch(1);
                var allowCommit=new CountDownLatch(1);
                var writer=executor.submit(()->tx(TransactionDefinition.ISOLATION_READ_COMMITTED).execute(s->{
                    db.update("UPDATE isolation_probe SET value=200 WHERE id=1");
                    db.update("INSERT INTO isolation_probe(id,value) VALUES (2,200)");
                    written.countDown();
                    try {
                        if(!allowCommit.await(8,TimeUnit.SECONDS)) throw new BankException("Reader timeout");
                    } catch(InterruptedException e){Thread.currentThread().interrupt();throw new BankException("Writer interrupted");}
                    return null;
                }));
                int beforeCommit;
                try {
                    if(!written.await(8,TimeUnit.SECONDS)) throw new BankException("Writer timeout");
                    beforeCommit=read(); // I: other connection has written but not committed.
                } catch(InterruptedException e){Thread.currentThread().interrupt();throw new BankException("Reader interrupted");}
                finally {allowCommit.countDown();}
                try{writer.get(8,TimeUnit.SECONDS);}
                catch(Exception e){throw new BankException("Writer failed: "+e.getClass().getSimpleName());}
                int second=read(), secondCount=count();
                return Map.of("isolation",level,"firstRead",first,"whileWriterUncommitted",beforeCommit,
                        "secondRead",second,"writerCommitted",200,"dirtyRead",first!=beforeCommit,
                        "nonRepeatableRead",first!=second,"firstMatchingRows",firstCount,
                        "secondMatchingRows",secondCount,"phantomRead",firstCount!=secondCount);
            });
        }
    }
    private int count(){return db.queryForObject("SELECT count(*) FROM isolation_probe WHERE value>=100",Integer.class);}
    private int read(){return db.queryForObject("SELECT value FROM isolation_probe WHERE id=1",Integer.class);}
}
