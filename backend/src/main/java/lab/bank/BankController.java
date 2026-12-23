package lab.bank;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static lab.bank.Models.*;
@RestController
@RequestMapping("/api")
public class BankController {
    private final BankRepository repo; private final AccountService accounts; private final TransferService transfer; private final LabService lab; private final IsolationLab isolation;
    public BankController(BankRepository repo,AccountService accounts,TransferService transfer,LabService lab,IsolationLab isolation){this.repo=repo;this.accounts=accounts;this.transfer=transfer;this.lab=lab;this.isolation=isolation;}
    @GetMapping("/customers") public List<Customer> customers(){return repo.customers();}
    @PostMapping("/customers") public Customer customer(@Valid @RequestBody CustomerRequest r){return accounts.createCustomer(r);}
    @GetMapping("/accounts") public List<Account> accounts(){return repo.accounts();}
    @PostMapping("/accounts") public Account account(@Valid @RequestBody AccountRequest r){return accounts.createAccount(r);}
    @PostMapping("/transfers") public Movement transfer(@Valid @RequestBody MoveRequest r){return transfer.move(r,"TRANSFER");}
    @PostMapping("/payments") public Movement payment(@Valid @RequestBody MoveRequest r){return transfer.move(r,"PAYMENT");}
    @GetMapping("/history") public List<Movement> history(){return repo.history();}
    @GetMapping("/audit") public List<Audit> audit(){return repo.audit();}
    @PostMapping("/lab/propagation/{mode}") public Map<String,Object> propagation(@PathVariable String mode){return lab.propagation(mode);}
    @PostMapping("/lab/isolation/{mode}") public Map<String,Object> isolation(@PathVariable String mode){return isolation.run(mode);}
    @PostMapping("/lab/concurrent") public List<Map<String,Object>> concurrent(@Valid @RequestBody ConcurrentRequest r){return lab.concurrent(r);}
}
