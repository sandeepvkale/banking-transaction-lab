# Verification
Completed with Java 25.0.2, Spring Boot 4.0.10, PostgreSQL 17.12 and Angular 21.2.

- Backend and shipped Testcontainers test sources: javac release 25 compilation succeeded.
- Integration suite: 23 tests, 0 failures, 0 errors, 0 skipped. Because the builder had no Docker daemon, the verification run used a temporary copy of the exact test methods with only the Testcontainers database bootstrap replaced by a disposable local PostgreSQL 17.12 server. No test assertions were disabled. The shipped project retains Docker Testcontainers setup for your machine.
- Angular production application build: succeeded using Node 24 and the included package lock.
- REST validation and successful HTTP transfer were exercised by the integration suite.
- A real backend app start and GET /api/accounts were also verified using Java 25 and PostgreSQL 17.
- Browser-based end-to-end testing could not complete because the workspace's Chromium executable was missing. Docker Compose image build/start could not be exercised without Docker. Follow README for local browser and Compose verification.
- Durability: tested a committed ledger record on a separate JDBC connection. Physical crash recovery and restart were not automated; README includes a manual persistence experiment.

The project is intentionally educational, not a production banking or external payment system.
