package lab.bank;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import java.math.BigDecimal;
import java.util.*;
import static lab.bank.Models.*;

@Repository
public class BankRepository {
    private final JdbcTemplate db;
    private static final RowMapper<Account> ACCOUNT=(r,n)->new Account(r.getLong("id"),r.getLong("customer_id"),r.getString("name"),r.getBigDecimal("balance"),r.getString("currency"));
    private static final RowMapper<Movement> MOVE=(r,n)->new Movement(r.getObject("id",UUID.class),r.getLong("source_id"),r.getLong("target_id"),r.getBigDecimal("amount"),r.getString("kind"),r.getString("reference"),r.getObject("created_at",java.time.OffsetDateTime.class));
    public BankRepository(JdbcTemplate db){this.db=db;}
    public List<Customer> customers(){return db.query("SELECT * FROM customer ORDER BY id",(r,n)->new Customer(r.getLong("id"),r.getString("name")));}
    public long addCustomer(String name){return db.queryForObject("INSERT INTO customer(name) VALUES (?) RETURNING id",Long.class,name);}
    public long addAccount(long customerId,String name){return db.queryForObject("INSERT INTO account(customer_id,name,balance) VALUES (?,?,0) RETURNING id",Long.class,customerId,name);}
    public List<Account> accounts(){return db.query("SELECT * FROM account ORDER BY id",ACCOUNT);}
    public Account get(long id){return db.query("SELECT * FROM account WHERE id=?",ACCOUNT,id).stream().findFirst().orElseThrow(()->new BankException("Account not found: "+id));}
    // I: Lock both rows in stable ID order to serialize conflicting writes and reduce deadlocks.
    public List<Account> lockPair(long a,long b){
        return db.query("SELECT * FROM account WHERE id IN (?,?) ORDER BY id FOR UPDATE",ACCOUNT,a,b);
    }
    public void debit(long id,BigDecimal amount){
        // C: Atomic conditional debit protects the no-overdraft invariant.
        if(db.update("UPDATE account SET balance=balance-? WHERE id=? AND balance>=?",amount,id,amount)!=1)
            throw new BankException("Insufficient funds");
    }
    public void credit(long id,BigDecimal amount){db.update("UPDATE account SET balance=balance+? WHERE id=?",amount,id);}
    // I: PostgreSQL transaction advisory lock serializes duplicate request IDs.
    // A hash collision only causes extra waiting, not an incorrect match.
    public void lockRequest(UUID id){db.query("SELECT pg_advisory_xact_lock(hashtextextended(?::text,0))",r->{},id.toString());}
    public Optional<Movement> find(UUID id){return db.query("SELECT * FROM bank_transaction WHERE id=?",MOVE,id).stream().findFirst();}
    public void save(MoveRequest r,String kind){db.update("INSERT INTO bank_transaction(id,source_id,target_id,amount,kind,reference) VALUES (?,?,?,?,?,?)",r.requestId(),r.sourceId(),r.targetId(),r.amount(),kind,r.reference());}
    public List<Movement> history(){return db.query("SELECT * FROM bank_transaction ORDER BY created_at DESC LIMIT 100",MOVE);}
    public List<Audit> audit(){return db.query("SELECT * FROM attempt_audit ORDER BY id DESC LIMIT 100",(r,n)->new Audit(r.getLong("id"),r.getString("operation"),r.getString("detail"),r.getObject("created_at",java.time.OffsetDateTime.class)));}
}
