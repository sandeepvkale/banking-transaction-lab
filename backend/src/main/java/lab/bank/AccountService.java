package lab.bank;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import static lab.bank.Models.*;

@Service
public class AccountService {
    private final BankRepository repo;
    public AccountService(BankRepository repo){this.repo=repo;}
    // Parent customer + child account: REQUIRED transaction spans both inserts.
    @Transactional
    public Customer createCustomer(CustomerRequest r){
        long id=repo.addCustomer(r.name().trim()); // A: either both parent and child exist...
        repo.addAccount(id,r.accountName().trim()); // ...or both roll back; C: FK enforces relationship.
        return new Customer(id,r.name().trim()); // D: commit occurs at proxy boundary.
    }
    @Transactional
    public Account createAccount(AccountRequest r){return repo.get(repo.addAccount(r.customerId(),r.name().trim()));}
}
