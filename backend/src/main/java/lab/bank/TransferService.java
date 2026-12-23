package lab.bank;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.math.BigDecimal;
import static lab.bank.Models.*;

@Service
public class TransferService {
    private final BankRepository repo;
    private final AuditService audit;
    private final LedgerService ledger;
    public TransferService(BankRepository repo,AuditService audit,LedgerService ledger){this.repo=repo;this.audit=audit;this.ledger=ledger;}
    // A: One physical transaction for debit + credit + movement; RuntimeException rolls back.
    // I: READ_COMMITTED prevents dirty reads; the row locks below prevent concurrent overspending.
    @Transactional(propagation=Propagation.REQUIRED,isolation=Isolation.READ_COMMITTED)
    public Movement move(MoveRequest r,String kind){
        // C: Validate even if called outside HTTP (e.g. concurrent lab).
        if(r.amount()==null || r.amount().compareTo(BigDecimal.ZERO)<=0 || r.amount().scale()>2 || r.amount().precision()-r.amount().scale()>13
            || r.sourceId()==r.targetId() || r.requestId()==null || !("TRANSFER".equals(kind)||"PAYMENT".equals(kind)))
            throw new BankException("Invalid movement");
        repo.lockRequest(r.requestId()); // I: serialize duplicate submissions.
        var existing=repo.find(r.requestId());
        if(existing.isPresent()){
            var old=existing.get();
            if(old.sourceId()!=r.sourceId() || old.targetId()!=r.targetId() || old.amount().compareTo(r.amount())!=0 || !old.kind().equals(kind) || !old.reference().equals(r.reference()))
                throw new BankException("Request ID already used for a different movement");
            return old; // C: idempotency, no second debit.
        }
        audit.attempt(kind,"ATTEMPT "+r.requestId()); // REQUIRES_NEW, independent of A boundary.
        var locked=repo.lockPair(r.sourceId(),r.targetId()); // I: lock conflicting account updates.
        if(locked.size()!=2) throw new BankException("Source or target account not found");
        repo.debit(r.sourceId(),r.amount()); // A: step 1 (not yet committed); C: no overdraft.
        if(r.failAfterDebit()) throw new BankException("SIMULATED failure after debit: transaction rolled back");
        repo.credit(r.targetId(),r.amount()); // A: step 2; C: money conserved across both accounts.
        ledger.record(r,kind); // A: step 3; MANDATORY joins outer transaction.
        return repo.find(r.requestId()).orElseThrow();
        // D: Spring commits AFTER this method returns successfully, before caller receives result.
        // PostgreSQL WAL + fsync + synchronous_commit (default on) provide local crash durability.
        // Annotation itself is NOT the durability mechanism. A crash before commit rolls back.
    }
}
