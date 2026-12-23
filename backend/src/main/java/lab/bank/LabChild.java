package lab.bank;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class LabChild {
    private final JdbcTemplate db;
    public LabChild(JdbcTemplate db){this.db=db;}
    void mark(UUID token,String label){db.update("INSERT INTO lab_probe(token,label) VALUES (?,?)",token,label);}
    @Transactional(propagation=Propagation.REQUIRED)
    public void required(UUID t){mark(t,"child-required");throw new BankException("child fails");}
    @Transactional(propagation=Propagation.NESTED)
    public void nested(UUID t){mark(t,"child-nested");throw new BankException("rollback to savepoint");}
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void independent(UUID t){mark(t,"child-new");}
    @Transactional(propagation=Propagation.MANDATORY)
    public boolean mandatory(){return active();}
    @Transactional(propagation=Propagation.SUPPORTS)
    public boolean supports(){return active();}
    @Transactional(propagation=Propagation.NOT_SUPPORTED)
    public boolean notSupported(){return active();}
    @Transactional(propagation=Propagation.NEVER)
    public boolean never(){return active();}
    private boolean active(){return TransactionSynchronizationManager.isActualTransactionActive();}
}
