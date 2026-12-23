package lab.bank;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import static lab.bank.Models.*;

@Service
public class LedgerService {
    private final BankRepository repo;
    public LedgerService(BankRepository repo){this.repo=repo;}
    // MANDATORY: caller must already have a transaction; no orphan ledger writes.
    @Transactional(propagation=Propagation.MANDATORY)
    public void record(MoveRequest r,String kind){repo.save(r,kind);}
}
