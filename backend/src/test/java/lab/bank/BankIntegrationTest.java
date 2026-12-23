package lab.bank;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import java.math.BigDecimal;
import java.util.*;
import static lab.bank.Models.*;
import static org.assertj.core.api.Assertions.*;

@Testcontainers
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class BankIntegrationTest {
    @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r){
        r.add("spring.datasource.url",postgres::getJdbcUrl);
        r.add("spring.datasource.username",postgres::getUsername);
        r.add("spring.datasource.password",postgres::getPassword);
    }
    @org.springframework.boot.test.web.server.LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired BankRepository repo;
    @Autowired TransferService service;
    @Autowired AccountService accounts;
    @Autowired LedgerService ledger;
    @Autowired LabService lab;
    @Autowired IsolationLab isolation;

    // Do NOT annotate tests with @Transactional: we must observe actual proxy commits.
    @BeforeEach void reset(){
        db.update("DELETE FROM bank_transaction");db.update("DELETE FROM attempt_audit");db.update("DELETE FROM lab_probe");
        db.update("DELETE FROM account WHERE id NOT IN (101,102,103,104)");
        db.update("DELETE FROM customer WHERE id NOT IN (1,2,3)");
        db.update("UPDATE account SET balance=CASE id WHEN 101 THEN 1000 WHEN 102 THEN 500 WHEN 103 THEN 0 WHEN 104 THEN 250 END");
    }
    private BigDecimal money(String n){return new BigDecimal(n);}
    private MoveRequest move(String amount,boolean fail,long target){return new MoveRequest(101,target,money(amount),"Test",UUID.randomUUID(),fail);}
    private void balance(long id,String n){assertThat(repo.get(id).balance()).isEqualByComparingTo(n);}
    @Test void atomicSuccessfulTransfer(){
        var r=move("100.00",false,102);service.move(r,"TRANSFER");
        balance(101,"900");balance(102,"600");assertThat(repo.history()).hasSize(1);
    }
    @Test void atomicFailureAfterDebitRollsBackButIndependentAuditCommits(){
        assertThatThrownBy(()->service.move(move("100",true,102),"TRANSFER")).isInstanceOf(BankException.class);
        balance(101,"1000");balance(102,"500");assertThat(repo.history()).isEmpty();assertThat(repo.audit()).hasSize(1);
    }
    @Test void consistencyRejectsOverdraft(){
        assertThatThrownBy(()->service.move(move("1001",false,102),"TRANSFER")).isInstanceOf(BankException.class);
        balance(101,"1000");balance(102,"500");assertThat(repo.history()).isEmpty();
    }
    @Test void consistencyDatabaseRejectsInvalidBalance(){
        assertThatThrownBy(()->db.update("UPDATE account SET balance=-1 WHERE id=101")).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        balance(101,"1000");
    }
    @Test void paymentMovesFundsToMerchant(){
        service.move(move("75",false,103),"PAYMENT");balance(101,"925");balance(103,"75");
        assertThat(repo.history().getFirst().kind()).isEqualTo("PAYMENT");
    }
    @Test void paymentFailureRollsBack(){
        assertThatThrownBy(()->service.move(move("75",true,103),"PAYMENT")).isInstanceOf(BankException.class);
        balance(101,"1000");balance(103,"0");assertThat(repo.history()).isEmpty();
    }
    @Test void idempotencyPreventsDoubleDebit(){
        var request=move("100",false,102);
        assertThat(service.move(request,"TRANSFER").id()).isEqualTo(service.move(request,"TRANSFER").id());
        balance(101,"900");assertThat(repo.history()).hasSize(1);
    }
    @Test void idempotencyRejectsChangedPayload(){
        var request=move("100",false,102);service.move(request,"TRANSFER");
        var changed=new MoveRequest(101,102,money("200"),"Test",request.requestId(),false);
        assertThatThrownBy(()->service.move(changed,"TRANSFER")).isInstanceOf(BankException.class);
        balance(101,"900");
    }
    @Test void customerAndAccountCommitTogether(){
        var customer=accounts.createCustomer(new CustomerRequest("Test Customer","Current"));
        assertThat(repo.accounts()).anyMatch(a->a.customerId()==customer.id()&&a.balance().signum()==0);
    }
    @Test void invalidChildRollsBackParent(){
        int before=repo.customers().size();
        assertThatThrownBy(()->accounts.createCustomer(new CustomerRequest("Rollback Customer","x".repeat(101)))).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(repo.customers()).hasSize(before);
    }
    @Test void isolationConcurrentDebitsCannotOverspend(){
        var results=lab.concurrent(new ConcurrentRequest(101,102,money("700")));
        assertThat(results.stream().map(m->m.get("result")).toList()).containsExactlyInAnyOrder("COMMITTED","ROLLED_BACK");
        balance(101,"300");balance(102,"1200");assertThat(repo.history()).hasSize(1);
    }
    @Test void durabilityCommittedDataVisibleOnIndependentConnection() throws Exception {
        var r=move("15",false,102);service.move(r,"TRANSFER");
        try(var c=java.sql.DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
            var s=c.prepareStatement("SELECT amount FROM bank_transaction WHERE id=?")){
            s.setObject(1,r.requestId());try(var rs=s.executeQuery()){assertThat(rs.next()).isTrue();assertThat(rs.getBigDecimal(1)).isEqualByComparingTo("15");}
        }
        // Independent visibility proves commit, not physical crash recovery. See manual restart lab.
    }
    @Test void requiredExceptionMarksParentRollbackOnly(){
        var r=lab.propagation("REQUIRED");assertThat(r.get("outcome")).isEqualTo("UnexpectedRollbackException");
        assertThat(r.get("committedRows")).isEqualTo(List.of());
    }
    @Test void nestedFailureUsesSavepoint(){
        assertThat(lab.propagation("NESTED").get("committedRows")).isEqualTo(List.of("parent-before","parent-after"));
    }
    @Test void requiresNewSurvivesParentFailure(){
        assertThat(lab.propagation("REQUIRES_NEW").get("committedRows")).isEqualTo(List.of("child-new"));
    }
    @Test void mandatoryRejectsNoTransaction(){
        assertThatThrownBy(()->ledger.record(move("10",false,102),"TRANSFER")).isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
    }
    @Test void remainingPropagationFlags(){
        var r=lab.propagation("FLAGS");
        assertThat(r).containsEntry("SUPPORTS inside",true).containsEntry("SUPPORTS outside",false)
            .containsEntry("MANDATORY inside",true).containsEntry("MANDATORY outside","rejected")
            .containsEntry("NOT_SUPPORTED inside",false).containsEntry("NEVER outside",false).containsEntry("NEVER inside","rejected");
    }
    @Test void readCommittedSeesNewCommit(){assertThat(isolation.run("READ_COMMITTED")).containsEntry("firstRead",100).containsEntry("secondRead",200).containsEntry("dirtyRead",false).containsEntry("phantomRead",true);}
    @Test void readUncommittedMapsToReadCommittedInPostgres(){assertThat(isolation.run("READ_UNCOMMITTED")).containsEntry("secondRead",200);}
    @Test void repeatableReadKeepsSnapshot(){assertThat(isolation.run("REPEATABLE_READ")).containsEntry("secondRead",100).containsEntry("dirtyRead",false).containsEntry("phantomRead",false);}
    @Test void serializableKeepsSnapshot(){assertThat(isolation.run("SERIALIZABLE")).containsEntry("secondRead",100).containsEntry("dirtyRead",false).containsEntry("phantomRead",false);}
    @Test void restfulValidationAndTransfer() throws Exception {
        var client=java.net.http.HttpClient.newHttpClient();
        var uri=java.net.URI.create("http://localhost:"+port+"/api/transfers");
        String invalid="{\"sourceId\":101,\"targetId\":102,\"amount\":-5,\"reference\":\"REST\",\"requestId\":\""+UUID.randomUUID()+"\",\"failAfterDebit\":false}";
        var bad=java.net.http.HttpRequest.newBuilder(uri).header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString(invalid)).build();
        assertThat(client.send(bad,java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(400);
        String valid=invalid.replace("\"amount\":-5","\"amount\":5");
        var good=java.net.http.HttpRequest.newBuilder(uri).header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString(valid)).build();
        var response=client.send(good,java.net.http.HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        balance(101,"995");balance(102,"505");
    }
    @Test void defaultIsReadCommittedInThisDatabase(){assertThat(isolation.run("DEFAULT")).containsEntry("secondRead",200);}
}
