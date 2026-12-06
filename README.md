# Multi-Threaded Banking Transaction Processing System

A full-stack banking transaction processing system built with Spring Boot, Java 21, MySQL, and React/Vite. It handles concurrent financial operations safely using pessimistic database row locking, deterministic lock ordering, idempotency enforcement, structured audit/failure logging, and an isolated multi-threaded benchmark engine.

## 1. Project Overview

The system supports customer registration and authentication, account applications and admin approvals, deposits, withdrawals, and fund transfers. It also includes a multi-threaded transaction simulator capable of processing 50,000+ transactions using configurable bounded worker threads against an isolated benchmark database.

The primary objectives are transaction integrity, safe concurrent execution, reliable failure and rejection tracking, and measurable performance.

## 2. Key Features

- Customer registration, JWT authentication, and role-based access control (`CUSTOMER`, `ADMIN`).
- Customer account applications and admin approval/rejection workflow with unique account-number generation.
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
├── database/           MySQL primary/benchmark schemas, idempotent seed, indexes, and reports
├── docs/               Audit checklist, architecture/ER diagrams, design notes, and SQL analysis
├── frontend/           React/Vite web application (see frontend/README.md)
├── src/main/java/      Spring Boot controllers, DTOs, entities, repositories, services, config
├── src/main/resources/ Backend configuration (application.properties)
├── src/test/java/      Unit tests and MySQL concurrency integration tests
├── .env.example        Placeholder template for local backend environment variables
├── mvnw / mvnw.cmd     Maven Wrapper scripts (Unix / Windows)
└── pom.xml             Backend dependencies and Maven build configuration
```

## 5. System Architecture

The backend follows a layered architecture (Controller → Service → Repository → Entity) with separate DTOs, global HTTP exception mapping, and datasource routing:

```mermaid
flowchart LR
    Browser["React browser client"]
    Jwt["JWT authentication and role checks"]
    Api["Spring REST controllers"]
    Services["Banking and account services"]
    NormalTx["Transactional operations"]
    Gate["Benchmark execution gate"]
    Coordinator["Benchmark coordinator"]
    Workers["Bounded transaction workers"]
    Router["DatabaseRoutingDataSource"]
    MainDb[("banking_system")]
    BenchmarkDb[("banking_system_benchmark")]
    TestDb[("banking_system_test")]

    Browser -->|"Bearer JWT"| Jwt --> Api --> Services
    Services --> NormalTx --> Router --> MainDb
    Api --> Coordinator --> Gate
    Coordinator -->|"BENCHMARK thread context"| Router
    Coordinator --> Workers -->|"BENCHMARK context per task"| Router
    Router --> BenchmarkDb
    Tests["Automated tests"] -->|"test datasource URL"| TestDb
```

`DatabaseRoutingDataSource` defaults to the primary database outside an explicit benchmark scope. Test runs replace the primary datasource URL with the guarded `banking_system_test` database.

## 6. Database Design and Isolation

The system strictly isolates three MySQL catalogs:

1. **`banking_system` (Primary):** Customer profiles, authentication users, account applications, accounts, transactions, audit logs, and failed transactions.
2. **`banking_system_test` (Test):** Guarded database used by Spring Boot integration and concurrency tests (`TestDatabaseSafetyInitializer` rejects any other catalog).
3. **`banking_system_benchmark` (Benchmark):** Independent synthetic customer/account fixture, baseline balances (`benchmark_account_balance_baseline`), benchmark ledger tables, and saved benchmark runs (`simulation_benchmark_results`). Intentionally has no `users` table and never copies primary data.

### Database Scripts (`database/`)

- [`database/schema.sql`](database/schema.sql) — Primary `banking_system` table definitions.
- [`database/seed.sql`](database/seed.sql) — Idempotent sample customers and accounts for `banking_system` (never overwrites existing rows).
- [`database/indexes.sql`](database/indexes.sql) — Secondary query indexes on `banking_system`.
- [`database/reports.sql`](database/reports.sql) — Five analytical SQL reports for `banking_system`.
- [`database/benchmark-schema.sql`](database/benchmark-schema.sql) — Isolated `banking_system_benchmark` DDL.
- [`database/benchmark-fixture.sql`](database/benchmark-fixture.sql) — Stored-procedure fixture creating synthetic accounts (`BENCH000001`, `BENCH000002`) and fixed `10000.00` baselines.
- [`database/performance_analysis.md`](database/performance_analysis.md) & [`database/sql_query_performance_analysis.md`](database/sql_query_performance_analysis.md) — Archived historical notes (superseded by [`docs/performance-results.md`](docs/performance-results.md) and [`docs/sql-query-analysis.md`](docs/sql-query-analysis.md)).

### Entity Relationship Diagram

```mermaid
erDiagram
    CUSTOMERS o|--o| USERS : authenticates
    CUSTOMERS ||--o{ ACCOUNTS : owns
    CUSTOMERS ||--o{ ACCOUNT_APPLICATIONS : submits
    ACCOUNT_APPLICATIONS o|--o| ACCOUNTS : approves
    ACCOUNTS o|--o{ TRANSACTIONS : source
    ACCOUNTS o|--o{ TRANSACTIONS : destination
    TRANSACTIONS ||--o{ TRANSACTION_AUDIT_LOGS : records
    TRANSACTIONS ||--o| FAILED_TRANSACTIONS : failure_detail
    ACCOUNTS ||--o| BENCHMARK_ACCOUNT_BALANCE_BASELINE : baseline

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
    BENCHMARK_ACCOUNT_BALANCE_BASELINE {
        bigint account_id PK
        decimal balance
    }
    SIMULATION_BENCHMARK_RESULTS {
        bigint id PK
        varchar run_id UK
        int worker_threads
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
2. [`database/indexes.sql`](database/indexes.sql)
3. [`database/seed.sql`](database/seed.sql) *(optional sample data; idempotent)*

`CREATE TABLE IF NOT EXISTS` does not alter existing table definitions, and `indexes.sql` uses plain `CREATE INDEX`. For pre-existing installations, inspect `SHOW INDEX` and apply reviewed additive migrations rather than blindly re-running DDL/index scripts.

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

Start the Spring Boot backend (port `8080`):

```powershell
$env:SPRING_JPA_HIBERNATE_DDL_AUTO = "validate"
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
| `GET` | `/api/customer/dashboard` | Returns authenticated customer profile, accounts, and 5 recent transactions |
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
| `GET` | `/api/admin/accounts` | Lists all bank accounts |
| `GET` | `/api/admin/transactions` | Lists all transactions newest-first |
| `GET` | `/api/admin/applications/pending` | Lists pending account applications |
| `PATCH` | `/api/admin/applications/{applicationId}/approve` | Approves a pending application and creates an account |
| `PATCH` | `/api/admin/applications/{applicationId}/reject` | Rejects a pending application with a reason |

### Transaction Simulation & Benchmarks (`/api/simulation`)

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/simulation/run?totalTransactions=50000&workerThreads=10` | Resets benchmark balances from baseline and runs a benchmark (`workerThreads`: 1–20) |
| `GET` | `/api/simulation/benchmarks` | Lists saved benchmark results newest-first |
| `GET` | `/api/simulation/benchmarks/worker-count?workerThreads=10` | Filters saved benchmark results by worker count |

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

Validate and build the frontend:

```powershell
Set-Location .\frontend
npm run lint
npm run build
```

## 14. SQL Reports and Project Documentation

[`database/reports.sql`](database/reports.sql) provides five analytical queries for `banking_system`:
1. Top 10 accounts by successful transaction volume.
2. Failed transactions grouped by error category and reason (plus category summary).
3. Daily successful transaction count and amount by type.
4. Accounts exceeding `@min_transactions`.
5. Complete customer transaction history for `@customer_id`.

Detailed project documentation in `docs/`:
- [Audit checklist](docs/audit-checklist.md)
- [Architecture diagram](docs/architecture-diagram.md)
- [ER diagrams](docs/er-diagram.md)
- [Design decisions](docs/design-decisions.md)
- [Sample logs](docs/sample-logs.md)
- [Performance results](docs/performance-results.md)
- [SQL query analysis](docs/sql-query-analysis.md)

## 15. Troubleshooting

- **Datasource-name error at startup:** Verify `DB_URL` targets `banking_system` and `DB_TEST_URL` targets `banking_system_test`.
- **Benchmark endpoints unavailable:** Configure `DB_BENCHMARK_URL` (targeting `banking_system_benchmark`), `DB_BENCHMARK_USERNAME`, and `DB_BENCHMARK_PASSWORD`, and verify the benchmark schema and fixture before calling `/api/simulation/run`.
- **Schema validation fails:** Inspect table definitions and apply a reviewed additive migration instead of dropping tables.
- **Frontend cannot reach API:** Confirm the backend is running on port `8080`, check `VITE_API_BASE_URL`, and verify [`CorsConfig`](src/main/java/com/banking/transaction/config/CorsConfig.java).
- **401 / 403 responses:** Sign in for a fresh JWT and verify the required role (`CUSTOMER` or `ADMIN`).
- **JWT invalid after restart:** Set a stable Base64 `JWT_SECRET` (at least 32 bytes) in `.env` or environment variables.
