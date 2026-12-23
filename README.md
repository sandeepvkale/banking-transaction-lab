# Banking Transaction Lab
A standalone **educational** full-stack application for Java 25, Spring Boot 4.0.10, PostgreSQL 17 and Angular 21.2. All data is fictional. No previous project is required.

## Run the application (Docker)
Requirements: Docker Desktop / Docker Engine with Compose v2; internet to pull images and dependencies. Ports 4200, 8080 and 5432 must be free.

From this folder:
```bash
docker compose up --build -d
docker compose logs -f backend
```
Wait for "Started BankApplication". Open http://localhost:4200. The API is at http://localhost:8080/api/accounts. The frontend reverse-proxies /api to the backend; no browser CORS workaround is needed.

```bash
docker compose ps
docker compose down             # stop, keep data
docker compose up -d            # restart, keep existing balances/history
docker compose down -v          # DESTRUCTIVE: deletes this lab's data
docker compose up --build -d    # fresh seeded data
```

### Run without Docker for app processes
Docker is still used for PostgreSQL and integration tests. Install JDK 25, Maven 3.9+, Node 24 (Angular 21 also supports other listed versions).
```bash
docker compose up -d db
cd backend
mvn spring-boot:run
```
In another terminal:
```bash
cd frontend
npm ci
npm start
```
Open http://localhost:4200. The Angular dev proxy forwards API calls to localhost:8080.

### Automated tests
Install JDK 25 and Maven, ensure Docker is running, then:
```bash
cd backend
mvn clean test
```
Testcontainers launches an isolated PostgreSQL 17 container with random port; tests do NOT use the Compose database. No @Transactional on the test methods: each call must observe the actual service commit / rollback. See `BankIntegrationTest.java`. Frontend build: `cd frontend && npm ci && npm run build`.

## Architecture
```
Angular UI -> REST Controller -> Spring transactional service proxy
                                  |-> AccountService -> BankRepository
                                  |-> TransferService (REQUIRED)
                                      |-> AuditService (REQUIRES_NEW)
                                      |-> LedgerService (MANDATORY)
                                      |-> BankRepository -> JDBC -> PostgreSQL
                                  |-> LabService -> LabParent -> LabChild
                                  |-> IsolationLab -> TransactionTemplate
```
Spring JDBC (JdbcTemplate) was deliberately chosen over JPA because it makes actual SQL locks, database constraints, and JDBC savepoints visible; JPA persistence context behavior would complicate a NESTED experiment. All transactional methods are called from separate Spring-managed beans.

### Data model
- Customer (parent) 1 — N Account (child), foreign key account.customer_id. Deletion of customers with accounts is restricted.
- Account 1 — N BankTransaction (as source), and Account 1 — N BankTransaction (as destination). Transfer and payment use one common monetary movement table.
- AttemptAudit is independent: it is not linked by foreign key to an uncommitted ledger record.
- LabProbe and IsolationProbe are dedicated to learning; they are not bank balances.

All balances are EUR with NUMERIC(15,2), Java BigDecimal. Accounts created in the UI start at zero. Initial nonzero balances are seed funds; no arbitrary deposit endpoint exists. Payment = local settlement-account movement, NOT a real external payment integration.

## ACID: start here
Open `backend/src/main/java/lab/bank/TransferService.java`. Every key operation is tagged `A:`, `C:`, `I:`, `D:`. Also read BankRepository, AccountService, LedgerService, AuditService and schema.sql.

| Property | Mechanism in this project | What to observe |
|---|---|---|
| A — Atomicity | @Transactional, same JDBC connection, REQUIRED and MANDATORY | debit, credit and movement all commit or all roll back |
| C — Consistency | validation, BigDecimal, FK, checks, conditional debit, balanced postings, request UUID uniqueness | no overdraft, EUR only, positive payment, no orphan accounts, no duplicate debit |
| I — Isolation | READ_COMMITTED + SELECT FOR UPDATE ordered row locks + transaction advisory lock for request ID | simultaneous debits cannot spend the same funds twice |
| D — Durability | PostgreSQL commits WAL with fsync/synchronous_commit; named data volume | committed balances and ledger survive restart |

These are complementary properties, not four separate annotations. Spring defines the scope and delegates to JDBC; PostgreSQL supplies physical transactions. A runtime exception normally causes rollback; a checked exception normally does not unless rollbackFor is configured. A return from a method body is not itself a commit: the Spring proxy commits before returning to the external caller. A commit can itself fail.

## Hands-on scenarios (GUI)
Use a fresh database for the exact expected values below or adapt amounts to current balances. Initial balances: Alice Current #101 €1000, Bob Current #102 €500, Utility Merchant #103 €0, Alice Savings #104 €250. Total €1750 throughout successful or failed movements.

1. **Atomicity success:** transfer €100 from 101 to 102; new key, failure unchecked. Expect Alice €900, Bob €600; one committed history entry.
2. **Atomicity failure:** same amount, new key, enable failure after debit. Expect HTTP 409, both balances unchanged, no new movement row. An ATTEMPT audit entry survives.
3. **Consistency:** try €1200 from 101 to 102; new key. Expect insufficient funds, no negative balance. Try zero, negative, same account; form/REST rejects. DB check independently protects balance.
4. **Payment:** choose Payment, destination 103, new key, €75. Expect merchant +€75, Alice −€75; history kind PAYMENT.
5. **Idempotency:** after a successful request, submit again WITHOUT changing the UUID or payload. Expect the same movement ID and no new debit. Change amount while keeping UUID: HTTP 409. Use New key for a new intentional transfer.
6. **Parent/child:** create customer and first account. Both commit; new account €0. The automated test calls service with oversized child name (DB rejects) and verifies parent disappears too.
7. **Isolation / overspending:** reset fresh data before this scenario, select 101→102, run concurrent €700 each. Exactly one commits and one rejects: Alice €300, Bob €1200, total unchanged. The two independent threads enter Spring proxy on separate connections; the second waits for row locks before checking balance.
8. **Durability:** complete payment then record balances and history ID. Stop/restart backend and PostgreSQL while keeping named volume; verify same data. To verify configuration:
```bash
docker compose exec db psql -U bank -d bank -c "SHOW fsync;"
docker compose exec db psql -U bank -d bank -c "SHOW synchronous_commit;"
docker compose restart db backend
```
Wait for API recovery, refresh UI. Restart demonstrates persisted data, not a destructive power-failure simulation. Durability depends on storage/configuration; a named volume isn't a backup, and a single DB has no HA.

## Propagation: parent SERVICE → child SERVICE
This is separate from the relational Customer → Account parent-child relationship. All seven values are executable in the GUI.

| Mode | Inside a parent transaction | Outside | Expected lab |
|---|---|---|---|
| REQUIRED | Join | Start | Child runtime failure caught by parent still marks shared transaction rollback-only; no rows; UnexpectedRollbackException |
| REQUIRES_NEW | Suspend parent; new physical transaction | Start | Child row commits; parent fails; only child-new survives |
| NESTED | JDBC savepoint in same transaction | Start | Child rollback to savepoint; parent-before/parent-after commit |
| MANDATORY | Join | Reject | true inside; rejected outside |
| SUPPORTS | Join | No actual transaction | true inside; false outside |
| NOT_SUPPORTED | Suspend parent | No actual transaction | false inside |
| NEVER | Reject | No actual transaction | rejected inside; false outside |

For REQUIRED, catching an exception inside parent does not clear a rollback-only marker. For NESTED, if parent later rolls back, even a successful nested child is lost. For REQUIRES_NEW, another connection is used: avoid touching rows locked by the suspended transaction; size connection pool for concurrency. An independent audit records attempts only, not success before the main commit. A database FK to an uncommitted parent would be inappropriate in the independent audit.

## Isolation levels in PostgreSQL
The GUI reads a dedicated probe value (100) and count (1), then a second virtual thread updates the value to 200 and inserts a second matching row. The first transaction reads while those writes are uncommitted; after the writer commits, it reads again and repeats the count. This demonstrates dirty-read prevention, non-repeatable reads and phantoms on actual PostgreSQL connections. No money is moved.

| Spring isolation | Dirty reads | Non-repeatable read | Phantom reads | Expected first → second |
|---|---|---|---|---|
| DEFAULT | DB default | allowed by READ_COMMITTED default | allowed | 100 → 200 |
| READ_UNCOMMITTED | prevented by PostgreSQL | allowed | allowed | 100 → 200 |
| READ_COMMITTED | prevented | allowed | allowed | 100 → 200 |
| REPEATABLE_READ | prevented | prevented | prevented by PostgreSQL snapshot | 100 → 100 |
| SERIALIZABLE | prevented | prevented | prevented | 100 → 100 |

Dirty read: reading uncommitted data. Non-repeatable read: reread the same row and see a committed change. Phantom: repeat a predicate query and see newly matching rows. SERIALIZABLE also detects non-serializable transaction patterns and may abort with SQLSTATE 40001. Real applications retry the entire transaction in a new transaction, with bounded backoff and stable idempotency key. REPEATABLE_READ can also abort concurrent updates; stronger isolation is not a substitute for retries. The included experiment demonstrates snapshot behavior; it does not claim that every possible anomaly is tested.

### Spring pitfalls
- Call via another managed bean: self-invocation bypasses the default transaction proxy. Private methods cannot be independently advised by the standard proxy.
- Checked exceptions: use @Transactional(rollbackFor = SomeCheckedException.class) when business rules require rollback.
- @Transactional(readOnly=true) is a hint, not a universal write prohibition.
- Isolation is established when beginning a physical transaction; joining an existing transaction does not upgrade it. This project sets validateExistingTransaction=true to reject conflicting explicit characteristics.
- A transaction is thread-bound. A separately submitted executor task does not inherit the parent's transaction.
- Do not hold DB locks while calling external banking providers. For actual external payments, persist an outbox event with the local transfer, then process idempotently; saga/compensation and reconciliation are needed.
- Neither isolation alone nor Java synchronized alone prevents every lost update in a multi-instance service. Use DB locking/conditional update/optimistic version and database constraints.

## API quick reference
All paths prefixed with /api.
| Method | Path | Purpose |
|---|---|---|
| GET / POST | /customers | list / create customer and account |
| GET / POST | /accounts | list / add child account |
| POST | /transfers | atomic transfer |
| POST | /payments | local payment |
| GET | /history | most recent 100 committed movements |
| GET | /audit | most recent 100 independent attempts |
| POST | /lab/propagation/REQUIRED | also NESTED, REQUIRES_NEW, FLAGS |
| POST | /lab/isolation/READ_COMMITTED | any Spring isolation enum including DEFAULT |
| POST | /lab/concurrent | two racing transfers |

Example (bash; change UUID for each unique transfer):
```bash
curl -i http://localhost:8080/api/transfers -H 'Content-Type: application/json' -d '{
 "sourceId":101,"targetId":102,"amount":100.00,"reference":"Sample transfer",
 "requestId":"04cebb57-df96-4eb6-925c-2375e58c0a00","failAfterDebit":false
}'
curl -i http://localhost:8080/api/lab/propagation/NESTED -X POST
curl -i http://localhost:8080/api/lab/isolation/REPEATABLE_READ -X POST
curl -i http://localhost:8080/api/lab/concurrent -H 'Content-Type: application/json' -d '{"sourceId":101,"targetId":102,"amount":700}'
```

## Learning project limitations
Local only; no authentication/authorization, TLS, real customers, external providers, production double-entry accounting, disaster recovery or regulatory/audit controls. Seed values, demo failure switch and lab endpoints must never be exposed publicly; Compose binds published ports to localhost. Schema initialization is intentionally simple and idempotent for training; production would use versioned migrations. History is capped at 100 rows; no pagination. Production would also need explicit merchant validation, ownership authorization, secure secrets, rate limiting, metrics, and appropriately scoped idempotency keys. Do not treat this as deployable banking software.

## References
- Spring Boot system requirements: https://docs.spring.io/spring-boot/4.0/system-requirements.html
- Spring transaction propagation: https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/tx-propagation.html
- PostgreSQL transaction isolation: https://www.postgresql.org/docs/17/transaction-iso.html
- Angular version compatibility: https://angular.dev/reference/versions
