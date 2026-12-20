# Multi-Threaded Banking Transaction Processing System

A full-stack banking transaction processing system built with Spring Boot, Java 21, MySQL, and React/Vite. It handles concurrent financial operations safely using pessimistic database row locking, deterministic lock ordering, idempotency enforcement, structured audit/failure logging, and an isolated multi-threaded benchmark engine.

## 1. Project Overview

The system supports customer registration and authentication, account applications and admin approvals, deposits, withdrawals, and fund transfers. It also includes a multi-threaded transaction simulator capable of processing 50,000+ transactions using configurable bounded worker threads against an isolated benchmark database.

The primary objectives are transaction integrity, safe concurrent execution, reliable failure and rejection tracking, and measurable performance.

## 2. Key Features

- Customer registration, JWT authentication, and role-based access control (`CUSTOMER`, `ADMIN`).
- Customer account applications, admin approval/rejection workflow with unique account-number generation, and admin account freeze/unfreeze controls (`ACTIVE` / `FROZEN`).
- Deposit, withdrawal, and fund transfer operations with paginated, filterable transaction history.
- Pessimistic database row locking (`PESSIMISTIC_WRITE`) and deterministic ascending account-ID lock ordering during transfers to prevent negative balances and deadlocks.
- Idempotency enforcement via unique `idempotency_key` and `transaction_reference` database constraints with safe concurrent-retry handling.
- Separate `REQUIRES_NEW` audit and failure/rejection persistence (`transaction_audit_logs`, `failed_transactions`) after financial transaction rollback.
- Multi-threaded transaction simulator using a bounded `ThreadPoolExecutor` (1–20 workers, queue capacity 1,000) and `ExecutorCompletionService`.
- Strict primary/test/benchmark database isolation via `DatabaseRoutingDataSource` and startup safety validators.
- Automated JUnit 5 + Mockito unit tests and MySQL concurrency integration tests.

## 3. Technology Stack

| Technology | Purpose |
|---|---|
| Java 21 | Backend runtime and language |
| Spring Boot 4.2.0 | Application framework, REST APIs, Spring Security |
| Spring Data JPA / Hibernate | ORM, repositories, and pessimistic locking |
| HikariCP | Separate primary and benchmark connection pools |
| MySQL 8.0 | Relational database (`banking_system`, `banking_system_test`, `banking_system_benchmark`) |
| JJWT 0.12.6 | Stateless JWT signing and verification |
| React 19 / Vite 8 | Customer and admin web frontend (see [`frontend/README.md`](frontend/README.md)) |
| Maven (Wrapper) | Backend build and dependency management |
| JUnit 5 / Mockito | Automated unit and concurrency integration testing |
| SLF4J / Logback | Structured application logging |

## 4. Folder Structure

```text
banking-system/
├── database/           MySQL primary/benchmark schemas, idempotent seed, indexes, migrations, and SQL reports
├── docs/               Canonical architecture/ER diagrams, design decisions, sample logs, SQL & performance analysis
├── frontend/           React/Vite web application (see frontend/README.md)
├── logs/               Runtime rolling logs generated locally by logback-spring.xml (ignored by Git)
├── src/main/java/      Spring Boot controllers, DTOs, entities, repositories, services, config
├── src/main/resources/ Backend configuration (application.properties, logback-spring.xml, META-INF metadata)
├── src/test/java/      Unit tests and MySQL integration/concurrency tests (banking_system_test)
├── .env.example        Placeholder template for local backend environment variables
├── mvnw / mvnw.cmd     Maven Wrapper scripts (Unix / Windows)
└── pom.xml             Backend dependencies and Maven build configuration
```

## 5. System Architecture

The backend follows a layered architecture (`Controller → Service → Repository → Entity`) with stateless JWT RBAC, structured MDC logging, read-only SQL reporting endpoints, and strict database isolation. See the full GitHub-rendered [Architecture Diagram (`docs/architecture-diagram.md`)](docs/architecture-diagram.md) and [Entity Relationship Diagrams (`docs/er-diagram.md`)](docs/er-diagram.md).

```mermaid
flowchart LR
    Browser["React + Vite Web App<br/>(Customer & Admin / Reports)"]
    Jwt["JwtAuthenticationFilter +<br/>Spring Security RBAC + MDC"]
    Api["REST Controllers<br/>(Auth, Customer, Admin, Reports)"]
    SimRead["TransactionSimulationController<br/>(Read-Only History Only)"]
    Services["Services & Transaction Engine<br/>(Locking, Idempotency, FailureLogging)"]
    BenchCli["BenchmarkCliRunner<br/>(Backend Terminal Only)"]
    Coordinator["BenchmarkCoordinatorService +<br/>Bounded Workers (1-20)"]
    Router["DatabaseRoutingDataSource"]
    MainDb[("banking_system<br/>Primary OLTP & Reports")]
    BenchmarkDb[("banking_system_benchmark<br/>Isolated Benchmark Fixture")]
    TestDb[("banking_system_test<br/>Automated Tests")]

    Browser -->|"Bearer JWT (no benchmark execution)"| Jwt --> Api --> Services
    Jwt --> SimRead -->|"read-only ThreadLocal route"| Coordinator
    Services --> Router -->|"default route"| MainDb
    BenchCli --> Coordinator -->|"ThreadLocal BENCHMARK scope"| Router -->|"benchmark pool"| BenchmarkDb
    Tests["JUnit 5 + MockMvc"] -->|"TestDatabaseSafetyInitializer"| TestDb
```

`DatabaseRoutingDataSource` defaults to the primary database outside an explicit benchmark scope. Test runs replace the primary datasource URL with the guarded `banking_system_test` database.

## 6. Database Design and Isolation

The system strictly isolates three MySQL catalogs:

1. **`banking_system` (Primary):** Customer profiles, authentication users, account applications, accounts, transactions, audit logs, and failed transactions.
2. **`banking_system_test` (Test):** Guarded database used by Spring Boot integration and concurrency tests (`TestDatabaseSafetyInitializer` rejects any other catalog).
3. **`banking_system_benchmark` (Benchmark):** Independent synthetic customer/account fixture, baseline balances (`benchmark_account_balance_baseline`), benchmark ledger tables, and saved benchmark runs (`simulation_benchmark_results`). Intentionally has no `users` table and never copies primary data.

### Database Scripts (`database/`)

- [`database/schema.sql`](database/schema.sql) — Primary `banking_system` table definitions (`customers`, `users`, `account_applications`, `accounts`, `transactions`, `transaction_audit_logs`, `failed_transactions`).
- [`database/seed.sql`](database/seed.sql) — Idempotent sample customers and accounts for `banking_system` (never overwrites existing rows).
- [`database/indexes.sql`](database/indexes.sql) — Idempotent secondary query indexes on `banking_system`.
- [`database/reports.sql`](database/reports.sql) — Standalone SQL versions of the five analytical reports for `banking_system`.
- [`database/migrations/V001__align_schema_defaults_and_indexes.sql`](database/migrations/V001__align_schema_defaults_and_indexes.sql) — Additive primary schema alignment migration.
- [`database/benchmark-schema.sql`](database/benchmark-schema.sql) — Isolated `banking_system_benchmark` DDL (synthetic benchmark accounts, baselines, and benchmark results; never run against `banking_system`).
- [`database/benchmark-fixture.sql`](database/benchmark-fixture.sql) — Stored-procedure fixture creating synthetic benchmark accounts (`BENCH000001`, `BENCH000002`) and fixed `10000.00` baselines inside `banking_system_benchmark` only.

For performance metrics and query optimization details, see [`docs/performance-analysis.md`](docs/performance-analysis.md) and [`docs/sql-query-analysis.md`](docs/sql-query-analysis.md).

### Entity Relationship Diagram (`banking_system` Primary Schema)

See [`docs/er-diagram.md`](docs/er-diagram.md) for full column/constraint definitions for both `banking_system` (7 domain tables) and `banking_system_benchmark` (8 tables, intentionally without `users`).

```mermaid
erDiagram
    CUSTOMERS o|--o| USERS : authenticates
    CUSTOMERS ||--o{ ACCOUNTS : owns
    CUSTOMERS ||--o{ ACCOUNT_APPLICATIONS : submits
    ACCOUNT_APPLICATIONS o|--o| ACCOUNTS : approves
    ACCOUNTS o|--o{ TRANSACTIONS : source
    ACCOUNTS o|--o{ TRANSACTIONS : destination
    TRANSACTIONS ||--o{ TRANSACTION_AUDIT_LOGS : records
    ACCOUNTS o|--o{ TRANSACTION_AUDIT_LOGS : audited_account
    TRANSACTIONS ||--o| FAILED_TRANSACTIONS : failure_detail

    CUSTOMERS {
        bigint customer_id PK
        varchar email UK
        varchar status
    }
    USERS {
        bigint user_id PK
        varchar email UK
        bigint customer_id FK
        varchar role
    }
    ACCOUNT_APPLICATIONS {
        bigint application_id PK
        bigint customer_id FK
        varchar status
    }
    ACCOUNTS {
        bigint account_id PK
        bigint customer_id FK
        bigint application_id FK
        varchar account_number UK
        decimal balance
    }
    TRANSACTIONS {
        bigint transaction_id PK
        varchar transaction_reference UK
        varchar idempotency_key UK
        bigint from_account_id FK
        bigint to_account_id FK
        varchar status
    }
    TRANSACTION_AUDIT_LOGS {
        bigint audit_id PK
        bigint transaction_id FK
        bigint account_id FK
    }
    FAILED_TRANSACTIONS {
        bigint failure_id PK
        bigint transaction_id FK
    }
```

## 7. Concurrency and Transaction Safety

- `ExecutorService` (`ThreadPoolExecutor`) with `ArrayBlockingQueue` (capacity 1,000) and `ExecutorCompletionService` for bounded batch execution (1–20 workers).
- `PESSIMISTIC_WRITE` row locking (`AccountRepository.findByIdForUpdate`) during all deposits, withdrawals, and transfers.
- Deterministic ascending account-ID lock ordering (`Math.min` then `Math.max`) during fund transfers to prevent deadlocks.
- Atomic `@Transactional` balance updates, ledger inserts, and audit writes; business rejections and unexpected failures roll back financial changes and persist audit/failure records via `FailureLoggingService` (`REQUIRES_NEW`).
- Idempotency enforced at both service and database levels (`idempotency_key` and `transaction_reference` unique constraints); concurrent idempotent retries return the winning transaction without applying it twice or reporting a recoverable conflict as a final failure.
- Verified concurrency case: starting with ₹10,000, concurrent ₹7,000 and ₹5,000 withdrawals allow at most one to succeed and never produce a negative balance.

See [`docs/sample-logs.md`](docs/sample-logs.md) for structured transaction log examples (which omit amounts, credentials, tokens, and customer PII).

## 8. Prerequisites

- Java 21 or later
- MySQL 8.0 or later
- Node.js and npm (for the React frontend)
- Git
- Maven (optional; `mvnw` / `mvnw.cmd` included)

## 9. Setup and Configuration

### Step 1: Clone the Repository

```bash
git clone https://github.com/Aashna076/banking-system.git
cd banking-system
```

### Step 2: Primary Database Setup (`banking_system`)

For a **new development database**, create the catalog and run the primary scripts in order:

```sql
CREATE DATABASE banking_system;
```

1. [`database/schema.sql`](database/schema.sql)
2. [`database/indexes.sql`](database/indexes.sql) *(idempotent index verification)*
3. [`database/seed.sql`](database/seed.sql) *(optional sample data; idempotent)*

For **pre-existing installations**, apply reviewed additive migrations rather than relying on `hibernate.ddl-auto=update`. The application defaults `spring.jpa.hibernate.ddl-auto` to `validate`; run [`database/migrations/V001__align_schema_defaults_and_indexes.sql`](database/migrations/V001__align_schema_defaults_and_indexes.sql) and [`database/indexes.sql`](database/indexes.sql) safely without dropping tables or overwriting rows.

### Step 3: Test Database Setup (`banking_system_test`)

Automated integration tests default to `jdbc:mysql://localhost:3306/banking_system_test`:

```sql
CREATE DATABASE banking_system_test;
```

`TestDatabaseSafetyInitializer` prevents integration tests from running against any catalog other than `banking_system_test`.

### Step 4: Benchmark Database Setup (`banking_system_benchmark`)

Confirm your connection target before provisioning the benchmark catalog:

```sql
SELECT DATABASE() AS selected_database;
SHOW TABLES FROM banking_system_benchmark;
```

1. Run [`database/benchmark-schema.sql`](database/benchmark-schema.sql) with a schema-provisioning account. Never run `schema.sql`, `indexes.sql`, `reports.sql`, or `seed.sql` against `banking_system_benchmark`.
2. Run [`database/benchmark-fixture.sql`](database/benchmark-fixture.sql) in MySQL Workbench with **Stop on Error disabled** so its cleanup statement executes if a precondition fails.
3. Verify the fixture before running any benchmark:

```sql
SELECT COUNT(*) AS account_count,
       SUM(status = 'ACTIVE' AND account_type = 'SAVINGS'
           AND balance = 10000.00) AS expected_accounts
FROM banking_system_benchmark.accounts;

SELECT COUNT(*) AS baseline_count,
       SUM(balance = 10000.00) AS expected_baselines
FROM banking_system_benchmark.benchmark_account_balance_baseline;

SELECT c.email, a.account_number, a.account_type, a.status,
       a.balance, b.balance AS baseline_balance
FROM banking_system_benchmark.customers c
JOIN banking_system_benchmark.accounts a
  ON a.customer_id = c.customer_id
LEFT JOIN banking_system_benchmark.benchmark_account_balance_baseline b
  ON b.account_id = a.account_id
WHERE c.email = 'benchmark-customer@example.test'
ORDER BY a.account_number;
```

Both counts and sums must equal `2`, and the rows must show `BENCH000001` and `BENCH000002` as `ACTIVE` `SAVINGS` accounts with `10000.00` baselines. Never derive or overwrite baselines from post-benchmark balances.

### Step 5: Configure Environment Variables

Backend configuration is imported optionally from a root `.env` file, with OS environment variables and JVM system properties taking precedence. The `.env` file is ignored by Git and is never modified by the application.

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

| Variable | Purpose |
|---|---|
| `DB_URL` | Primary MySQL JDBC URL (must target `banking_system`) |
| `DB_USERNAME` / `DB_PASSWORD` | Primary database credentials |
| `DB_TEST_URL` | Test MySQL JDBC URL (must target `banking_system_test`) |
| `DB_BENCHMARK_URL` | Benchmark MySQL JDBC URL (`banking_system_benchmark`; blank disables benchmarks) |
| `DB_BENCHMARK_USERNAME` / `DB_BENCHMARK_PASSWORD` | Explicit benchmark credentials (never fall back to primary credentials) |
| `JWT_SECRET` | Base64-encoded secret (at least 32 bytes). If omitted, `LocalEnvironmentBootstrap` generates a random in-memory key per process (tokens invalidate on restart). |
| `APP_ADMIN_EMAIL` / `APP_ADMIN_PASSWORD` | Optional admin bootstrap credentials; skipped when blank |

For benchmark runtime least-privilege access, provision a dedicated MySQL user without DDL or `DELETE` privileges:

```sql
CREATE USER 'banking_benchmark_runtime'@'localhost'
  IDENTIFIED BY '<set-through-your-secret-manager>';
GRANT SELECT ON banking_system_benchmark.customers TO 'banking_benchmark_runtime'@'localhost';
GRANT SELECT, UPDATE ON banking_system_benchmark.accounts TO 'banking_benchmark_runtime'@'localhost';
GRANT SELECT, INSERT ON banking_system_benchmark.transactions TO 'banking_benchmark_runtime'@'localhost';
GRANT SELECT, INSERT ON banking_system_benchmark.transaction_audit_logs TO 'banking_benchmark_runtime'@'localhost';
GRANT SELECT, INSERT ON banking_system_benchmark.failed_transactions TO 'banking_benchmark_runtime'@'localhost';
GRANT SELECT ON banking_system_benchmark.benchmark_account_balance_baseline TO 'banking_benchmark_runtime'@'localhost';
GRANT SELECT, INSERT ON banking_system_benchmark.simulation_benchmark_results TO 'banking_benchmark_runtime'@'localhost';
```

### Step 6: Database Safety Rules

- Never drop or recreate existing production tables, and never run benchmarks against `banking_system`.
- `PrimaryDatabaseSafetyInitializer` enforces that the primary datasource targets `banking_system`.
- Benchmark execution fails closed when `DB_BENCHMARK_URL` is blank or unreachable, and resets only `banking_system_benchmark.accounts` from its baseline table.
- For existing schemas, prefer `SPRING_JPA_HIBERNATE_DDL_AUTO=validate` over `update` and apply reviewed additive migrations for schema changes.

## 10. Running the Application

Start the Spring Boot backend (port `8080`, defaults `spring.jpa.hibernate.ddl-auto` to `validate`):

```powershell
.\mvnw.cmd spring-boot:run
```

Start the React/Vite frontend (see [`frontend/README.md`](frontend/README.md) for frontend environment variables, dependencies, and scripts):

```powershell
Set-Location .\frontend
npm install
npm run dev
```

## 11. Authentication and Authorization

Protected endpoints require `Authorization: Bearer <JWT>`.

- Customer endpoints derive customer identity strictly from the authenticated Spring Security principal (`AuthenticatedCustomerService`) and verify account ownership.
- `/api/customer/**` requires role `CUSTOMER`.
- `/api/admin/**` and `/api/simulation/**` require role `ADMIN`.
- Note: The development frontend stores the JWT in `localStorage` for convenience; production deployments should use an `HttpOnly`, `Secure`, `SameSite` cookie strategy with CSRF protection.

## 12. REST API Overview

### Authentication (`/api/auth`)

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/auth/register` | Registers a new customer profile and `CUSTOMER` user |
| `POST` | `/api/auth/login` | Authenticates credentials and returns a JWT |

### Customer Portal (`/api/customer`)

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/customer/dashboard` | Returns authenticated customer profile, accounts, and the single latest transaction (`recentTransactions`, max 1 item) |
| `GET` | `/api/customer/applications` | Lists the customer's account applications |
| `POST` | `/api/customer/applications` | Submits a `SAVINGS` or `CURRENT` account application |
| `GET` | `/api/customer/transactions` | Paginated, filterable history (`page`, `size`, `type`, `status`, `reference`) |
| `POST` | `/api/customer/transactions/deposit` | Idempotent deposit into an owned active account |
| `POST` | `/api/customer/transactions/withdraw` | Idempotent withdrawal from an owned active account |
| `POST` | `/api/customer/transactions/transfer` | Idempotent transfer from an owned active account to an active destination |

### Admin Portal (`/api/admin`)

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/admin/dashboard` | Returns system-wide counts for customers, accounts, applications, and transactions |
| `GET` | `/api/admin/customers` | Lists all customers with account counts |
| `GET` | `/api/admin/accounts/paged` | Server-paginated accounts (`page`, `size`, `status`, `search`, `sortBy`, `sortDir`) |
| `GET` | `/api/admin/accounts/summary` | Aggregate account counts by status and total balance |
| `GET` | `/api/admin/accounts` | Legacy bounded array compatibility endpoint (returns newest 100 accounts) |
| `PATCH` | `/api/admin/accounts/{accountId}/freeze` | Freezes an active customer bank account (`FROZEN`) |
| `PATCH` | `/api/admin/accounts/{accountId}/unfreeze` | Unfreezes a frozen customer bank account (`ACTIVE`) |
| `GET` | `/api/admin/transactions/paged` | Server-paginated transactions (`page`, `size`, `type`, `status`, `search`, `sortDir`) |
| `GET` | `/api/admin/transactions/summary` | Aggregate transaction counts by status and total settled amount |
| `GET` | `/api/admin/transactions` | Legacy bounded array compatibility endpoint (returns newest 100 transactions) |
| `GET` | `/api/admin/applications/pending` | Lists pending account applications |
| `PATCH` | `/api/admin/applications/{applicationId}/approve` | Approves a pending application and creates an account |
| `PATCH` | `/api/admin/applications/{applicationId}/reject` | Rejects a pending application with a reason |

### Admin SQL Reports (`/api/admin/reports`, `ADMIN` role only)

Read-only analytics endpoints powering the Admin Panel **Reports** page (`/admin/reports`). All endpoints return HTTP `401` when unauthenticated and `403` for `CUSTOMER` tokens, and run strictly against the primary catalog (`banking_system`, or `banking_system_test` during tests).

| Method | Endpoint | Query Parameters | Business Rule & Behavior |
|---|---|---|---|
| `GET` | `/api/admin/reports/top-accounts` | `limit` (default `10`, valid `>= 1`, capped at `50`) | Ranks accounts by settled `SUCCESS` transaction count (`transactionCount DESC, totalAmount DESC, accountId ASC`). Transfers between distinct accounts count once per participating account; self-transfers count once; `FAILED`/`REJECTED`/`PENDING` excluded. |
| `GET` | `/api/admin/reports/failed-transactions` | `page` (`0`), `size` (`10`, valid `1..100`) | Server-side paginated breakdown of canonical `FAILED` and `REJECTED` transactions grouped by `status`, `errorCategory`, and `failureReason` (`'Unspecified reason'` fallback). Left-joins `failed_transactions` (`transaction_id UNIQUE`) without joining audit logs so no transaction is double-counted. |
| `GET` | `/api/admin/reports/daily-transaction-summary` | `startDate`, `endDate` (`YYYY-MM-DD`, default last 30 days, max 366-day span), `type` (optional `DEPOSIT`/`WITHDRAWAL`/`TRANSFER`), `page` (`0`), `size` (`10`, valid `1..100`) | Server-side paginated settled `SUCCESS` count and amount per date and type (`transaction_date DESC, transaction_type ASC`). Rejects inverted or oversized date ranges with HTTP `400`. |
| `GET` | `/api/admin/reports/accounts-above-threshold` | `minTransactions` (default `10`, valid `0..1000000`), `page` (`0`), `size` (`10`, valid `1..100`) | Server-side paginated accounts with strictly `> N` unique transaction participations across all recorded attempts (excluding `= N` and avoiding self-transfer/audit duplication), sorted deterministically. |
| `GET` | `/api/admin/reports/customers/search` | `query` (optional name/email/`CUS-<id>`/`id`, max 100 chars), `limit` (default `20`, capped at `50`) | Returns bounded matching customer summaries (`customerId`, name, `email`, `status`, `accountCount`, `createdAt`) without passwords, tokens, or unnecessary personal fields. |
| `GET` | `/api/admin/reports/customers/{customerId}/transactions` | `page` (`0`), `size` (`10`, valid `1..100`), `type`, `status`, `reference`, `sortDir` (`DESC`/`ASC`) | Server-side paginated customer history ordered deterministically (`createdAt, transactionId`). Validates customer existence (`404` when missing) and preserves Phase 1 visibility rules (incoming `FAILED`/`REJECTED` transfers remain hidden from recipients while sender rejections and outgoing/self transfers remain visible). |

### Transaction Simulation & Benchmarks (`/api/simulation`)

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/simulation/benchmarks` | Lists saved benchmark results newest-first (read-only) |
| `GET` | `/api/simulation/benchmarks/worker-count?workerThreads=10` | Filters saved benchmark results by worker count (read-only) |

### Backend-Only Benchmark Execution (Terminal)

Benchmark execution is strictly backend-only (`BenchmarkCliRunner`) and routes exclusively to `banking_system_benchmark`. The React frontend has no benchmark pages, navigation links, dashboard panels, or API calls.

Run all four assignment configurations sequentially in Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--app.benchmark.run=true --app.benchmark.transactions=50000 --app.benchmark.workers=1"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--app.benchmark.run=true --app.benchmark.transactions=50000 --app.benchmark.workers=5"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--app.benchmark.run=true --app.benchmark.transactions=50000 --app.benchmark.workers=10"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--app.benchmark.run=true --app.benchmark.transactions=50000 --app.benchmark.workers=20"
```

Supported CLI options:
- `--app.benchmark.run=true` (required to activate `BenchmarkCliRunner` in non-web mode)
- `--app.benchmark.transactions=<count>` or `--transactions=<count>` (default: `50000`)
- `--app.benchmark.workers=<1..20>` or `--workers=<1..20>` (default: `10`)

Printed terminal output includes:
- Run ID and Workload Seed
- Total Transactions and Worker Threads
- Successful Transactions and Failed Transactions (with `Successful + Failed = Total` verification)
- Execution Time (ms and seconds) and Transactions Per Second (TPS)

## 13. Testing and Verification

Run the full backend test suite (unit tests + MySQL integration/concurrency tests against `banking_system_test`):

```powershell
.\mvnw.cmd clean test
```

Run focused Mockito-only unit tests (no MySQL connection required):

```powershell
.\mvnw.cmd "-Dtest=TransactionServiceTest,CustomerTransactionServiceTest,AccountApplicationServiceTest" test
```

Compile-only check:

```powershell
.\mvnw.cmd -DskipTests compile
```

Validate, test, and build the frontend:

```powershell
Set-Location .\frontend
npm run lint
node --test .\src\utils\pagination.test.mjs .\src\utils\reports.test.mjs
npm run build
```

### Project & Verification Status

- **Backend Automated Tests:** `177` tests passed (`0` failures, `0` errors, `0` skipped), including `AdminReportServiceTest`, `AdminReportIntegrationTest`, `AccountServiceTest`, `AdminDashboardServiceTest`, `TransactionConcurrencyTest` (including `TransactionRepository` disjoint `UNION ALL` + `:branchLimit` regression coverage), freeze/unfreeze, authentication/authorization, and database isolation tests.
- **Frontend Lint, Tests & Build:** `npm run lint` (`eslint .`), `node --test` (`10` helper tests in `src/utils/*.test.mjs`), and `npm run build` (`vite build`) passed with `0` errors; no benchmark execution controls or `/api/simulation/*` triggers exist in the React frontend.
- **Backend CLI Benchmark (`banking_system_benchmark`, `2026-12-10`):** Verified across all four 50,000-transaction configurations (`1` worker: `112.78 TPS`, `5` workers: `177.08 TPS`, `10` workers: `229.69 TPS`, `20` workers: `236.03 TPS`; `Successful + Failed = 50,000` on every run) with zero impact on `banking_system`. See [Performance analysis](docs/performance-analysis.md).
- **Database & Query Audit:** Customer history queries (`TransactionRepository`) optimized to disjoint `UNION ALL` with `:branchLimit` keyset capping and Admin SQL Reports implemented without adding DDL migrations or redundant indexes (see [SQL query analysis](docs/sql-query-analysis.md)); `database/indexes.sql` made idempotent; `database/migrations/V001__align_schema_defaults_and_indexes.sql` created and reviewed as an idempotent schema-alignment script (its execution status on the existing database is unverified and has not been independently confirmed as executed); `customers.phone` confirmed non-unique by business rules; `200,300` pre-isolation historical `SIM-*` records verified isolated to legacy test accounts and preserved.
- **Browser Verification:** Core React/Spring Boot flows through Phase 3 were manually verified by the user; automated Chrome DevTools verification of the `/admin/reports` React UI was blocked (`DevToolsActivePort` unavailable in terminal environment).
- **Documentation Note:** Official assignment PDFs (`Assignment_Banking_Transaction_System.pdf` and `Assignment_Banking_Transaction_System_Candidate_Briefing.pdf`) were kept local outside the repository.

## 14. SQL Reports and Project Documentation

The five assignment SQL reports are available both in the React Admin Panel (**Reports** sidebar link → `/admin/reports`) backed by `/api/admin/reports/**` REST endpoints and as standalone scripts in [`database/reports.sql`](database/reports.sql):
1. **Top 10 Accounts by Transaction Volume** — settled (`SUCCESS`) participating account counts and total amounts without double-counting self-transfers.
2. **Failed & Rejected Transactions Grouped by Reason** — canonical `FAILED` and `REJECTED` status/category/reason counts and unsettled amounts without audit-log multiplication.
3. **Daily Transaction Amount by Transaction Type** — settled (`SUCCESS`) daily totals filtered by date window and optional transaction type.
4. **Accounts With More Than N Transactions** — parameterized `HAVING COUNT(*) > N` across unique account participations.
5. **Complete Transaction History for a Selected Customer** — bounded customer search plus server-paginated history (`page=0`, `size=10`) preserving Phase 1 visibility rules.

Detailed project documentation in `docs/`:
- [Architecture diagram](docs/architecture-diagram.md)
- [ER diagrams](docs/er-diagram.md)
- [Performance analysis](docs/performance-analysis.md)
- [SQL query analysis](docs/sql-query-analysis.md)
- [Sample logs](docs/sample-logs.md)
- [Design decisions](docs/design-decisions.md)
- [Audit checklist](docs/audit-checklist.md)

## 15. Troubleshooting

- **Datasource-name error at startup:** Verify `DB_URL` targets `banking_system` and `DB_TEST_URL` targets `banking_system_test`.
- **Benchmark CLI unavailable:** Configure `DB_BENCHMARK_URL` (targeting `banking_system_benchmark`), `DB_BENCHMARK_USERNAME`, and `DB_BENCHMARK_PASSWORD`, and verify the benchmark schema and fixture before running the backend benchmark command.
- **Schema validation fails:** Inspect table definitions and apply a reviewed additive migration instead of dropping tables.
- **Frontend cannot reach API:** Confirm the backend is running on port `8080`, check `VITE_API_BASE_URL`, and verify [`CorsConfig`](src/main/java/com/banking/transaction/config/CorsConfig.java).
- **401 / 403 responses:** Sign in for a fresh JWT and verify the required role (`CUSTOMER` or `ADMIN`).
- **JWT invalid after restart:** Set a stable Base64 `JWT_SECRET` (at least 32 bytes) in `.env` or environment variables.
