package lab.bank;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class AuditService {
    private final JdbcTemplate db;
    public AuditService(JdbcTemplate db){this.db=db;}
    // REQUIRES_NEW: independent physical transaction; survives outer rollback.
    // Record an ATTEMPT, never a successful payment before outer transaction commits.
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void attempt(String operation,String detail){
        db.update("INSERT INTO attempt_audit(operation,detail) VALUES (?,?)",operation,detail);
        // D: This independent transaction is committed by the Spring proxy on return.
    }
}
