package lab.bank;
import javax.sql.DataSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@SpringBootApplication
@EnableTransactionManagement
public class BankApplication {
    public static void main(String[] args) { SpringApplication.run(BankApplication.class,args); }
    // Explicit JDBC transaction manager to support real PostgreSQL savepoints for NESTED.
    @Bean JdbcTransactionManager transactionManager(DataSource ds) {
        var manager = new JdbcTransactionManager(ds);
        manager.setNestedTransactionAllowed(true);
        manager.setValidateExistingTransaction(true);
        return manager;
    }
}
