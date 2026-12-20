# System Architecture

This document presents the canonical architecture of the **Multi-Threaded Banking Transaction Processing System**. Every component, security boundary, routing path, and database connection reflects the actual implemented codebase.

- **Entity Relationship Diagrams:** [`er-diagram.md`](er-diagram.md)
- **Structured Sample Logs:** [`sample-logs.md`](sample-logs.md)
- **SQL Query & Index Analysis:** [`sql-query-analysis.md`](sql-query-analysis.md)
- **Performance Analysis:** [`performance-analysis.md`](performance-analysis.md)

## End-to-End Architecture Diagram

```mermaid
flowchart TB
    subgraph FE["1. Presentation Layer — React 19 + Vite 8 (No Benchmark Execution)"]
        direction LR
        ReactRouter["React Router + ProtectedRoute<br/>(Login / Signup / Role Guards / 401 Redirect)"]
        CustomerUI["Customer Portal<br/>Dashboard (1 Latest Tx) · Deposit / Withdraw / Transfer<br/>Paginated Transaction History (Size 10)"]
        AdminUI["Admin Portal<br/>Overview · Customers · Approvals ·<br/>Accounts (Freeze / Unfreeze) · Transactions ·<br/>SQL Reports (/admin/reports)"]
        ApiClient["api.js (apiFetch)<br/>Bearer JWT Header<br/>Zero Benchmark Triggers"]

        ReactRouter --> CustomerUI
        ReactRouter --> AdminUI
        CustomerUI --> ApiClient
        AdminUI --> ApiClient
    end

    subgraph CLI["Backend Terminal Only — CLI Benchmark Runner"]
        CliRunner["BenchmarkCliRunner (ApplicationRunner)<br/>--app.benchmark.run=true<br/>1 / 5 / 10 / 20 Workers · 50,000+ Transactions<br/>Prints Run ID, Seed, Counts & TPS"]
    end

    subgraph SEC["2. Security & HTTP Boundary — Spring Security + Spring MVC"]
        direction LR
        JwtFilter["JwtAuthenticationFilter<br/>Bearer JWT Validation · Sets MDC correlationId"]
        SecurityRules["SecurityConfig (Stateless RBAC)<br/>/api/auth/** permitAll<br/>/api/customer/** ROLE_CUSTOMER<br/>/api/admin/** & /api/simulation/** ROLE_ADMIN"]
        ExHandler["GlobalExceptionHandler<br/>Sanitized 400 / 401 / 403 / 404 / 405 / 409 / 500 JSON"]

        JwtFilter --> SecurityRules
    end

    subgraph API["3. REST Controllers Layer (8 Controllers)"]
        direction LR
        AuthCtrl["AuthController<br/>(/api/auth)"]
        CustDashCtrl["CustomerDashboardController<br/>(/api/customer/dashboard)"]
        CustAppCtrl["AccountApplicationController<br/>(/api/customer/applications)"]
        CustTxCtrl["CustomerTransactionController<br/>(/api/customer/transactions)"]
        AdminDashCtrl["AdminDashboardController<br/>(/api/admin/dashboard, customers, accounts, transactions)"]
        AdminAppCtrl["AdminAccountApplicationController<br/>(/api/admin/applications)"]
        ReportCtrl["AdminReportController<br/>(/api/admin/reports/** · 5 SQL Reports)"]
        SimReadCtrl["TransactionSimulationController<br/>(Read-Only GET /api/simulation/benchmarks*)"]
    end

    subgraph SVC["4. Business Services, Locking & Failure Persistence"]
        direction LR
        AuthSvc["AuthService · LoginService · JwtService"]
        CustIdentitySvc["AuthenticatedCustomerService<br/>(Principal & Customer Lookup)"]
        CustDashSvc["CustomerDashboardService"]
        AppSvc["AccountApplicationService ·<br/>AccountNumberApprovalAttempt"]
        CustTxSvc["CustomerTransactionService<br/>Ownership + Idempotency Key Replay"]
        TxExecSvc["TransactionExecutionService<br/>BenchmarkExecutionGate ReadLock +<br/>Outcome & Structured Logging"]
        TxSvc["TransactionService (@Transactional)<br/>PESSIMISTIC_WRITE · Ascending account_id Lock Order<br/>ACTIVE vs FROZEN & Positive Balance Validation"]
        FailLogSvc["FailureLoggingService (REQUIRES_NEW)<br/>FAILED -> transactions + failed_transactions + audit<br/>REJECTED -> transactions + audit"]
        AdminDashSvc["AdminDashboardService"]
        AcctSvc["AccountService<br/>Freeze / Unfreeze &<br/>JdbcTemplate Baseline Reset"]
        ReportSvc["AdminReportService<br/>(Read-Only Reports 1–5)"]
    end

    subgraph BENCH["5. Multi-Threaded Benchmark Engine"]
        direction LR
        CoordSvc["BenchmarkCoordinatorService<br/>ReentrantLock Serialization · Benchmark DB Validation"]
        Gate["BenchmarkExecutionGate<br/>ReentrantReadWriteLock"]
        SimSvc["TransactionSimulatorService<br/>ThreadPoolExecutor (1–20 Workers, Queue 1,000)<br/>ExecutorCompletionService · Seeded Workload"]
        SimBenchSvc["SimulationBenchmarkService<br/>(REQUIRES_NEW Result Save & Queries)"]
        RouteCtx["DatabaseRouteContext<br/>ThreadLocal BENCHMARK Scope"]

        CoordSvc --> Gate
        CoordSvc --> SimSvc
        CoordSvc --> SimBenchSvc
        CoordSvc -->|"coordinator scope"| RouteCtx
        SimSvc -->|"worker task scope"| RouteCtx
    end

    subgraph DATA["6. Data Access & Dynamic Datasource Routing"]
        direction LR
        Repos["8 Spring Data JPA Repositories<br/>Disjoint UNION ALL History · Paginated Reports<br/>@EntityGraph Batch Hydration · PESSIMISTIC_WRITE"]
        Router["DatabaseRoutingDataSource<br/>(AbstractRoutingDataSource + DatabaseNameValidator)<br/>Default -> Primary Pool | BENCHMARK -> Benchmark Pool"]
        PrimaryPool["Primary HikariPool"]
        BenchmarkPool["Benchmark HikariPool<br/>(Explicit Separate Credentials · No Fallback)"]

        Repos --> Router
        Router -.->|"determineCurrentLookupKey()"| RouteCtx
        Router -->|"default route"| PrimaryPool
        Router -->|"BENCHMARK ThreadLocal only"| BenchmarkPool
    end

    subgraph DB["7. Strictly Isolated MySQL 8.0 Databases"]
        direction LR
        PrimaryDb[("banking_system<br/>Primary Customers, Users, Applications,<br/>Accounts, Transactions, Audit & Failures<br/>(PrimaryDatabaseSafetyInitializer)")]
        TestDb[("banking_system_test<br/>JUnit 5 + MockMvc Integration Suite<br/>(TestDatabaseSafetyInitializer)")]
        BenchmarkDb[("banking_system_benchmark<br/>Synthetic Accounts + Baselines + Results<br/>(Intentionally Has No users Table)")]
    end

    subgraph LOG["Cross-Cutting Observability (SLF4J + Logback + MDC)"]
        Logback["logback-spring.xml<br/>Console + Rolling File (logs/banking-system.log)<br/>Daily / 10MB Rotation · 14d / 200MB Cap<br/>Structured Key-Value + MDC correlationId · No Secrets/PII"]
    end

    ApiClient -->|"HTTP REST + Bearer JWT"| JwtFilter
    SecurityRules --> AuthCtrl
    SecurityRules --> CustDashCtrl
    SecurityRules --> CustAppCtrl
    SecurityRules --> CustTxCtrl
    SecurityRules --> AdminDashCtrl
    SecurityRules --> AdminAppCtrl
    SecurityRules --> ReportCtrl
    SecurityRules --> SimReadCtrl

    AuthCtrl --> AuthSvc
    CustDashCtrl --> CustIdentitySvc
    CustDashCtrl --> CustDashSvc
    CustAppCtrl --> CustIdentitySvc
    CustAppCtrl --> AppSvc
    CustTxCtrl --> CustIdentitySvc
    CustTxCtrl --> CustTxSvc
    AdminDashCtrl --> AdminDashSvc
    AdminDashCtrl --> AcctSvc
    AdminAppCtrl --> AppSvc
    ReportCtrl --> ReportSvc
    SimReadCtrl -->|"read-only history"| CoordSvc

    CustTxSvc --> TxExecSvc
    TxExecSvc --> Gate
    TxExecSvc --> TxSvc
    TxExecSvc -->|"after rollback"| FailLogSvc

    CliRunner -->|"CLI-only execution"| CoordSvc
    SimSvc -->|"executeSimulation*"| TxExecSvc
    CoordSvc -->|"verifyBenchmarkDatabaseAvailable"| Router
    CoordSvc -->|"resetBalancesToBaseline"| AcctSvc
    AcctSvc -->|"JdbcTemplate baseline update"| Router
    AcctSvc --> Repos

    AuthSvc --> Repos
    CustIdentitySvc --> Repos
    CustDashSvc --> Repos
    AppSvc --> Repos
    CustTxSvc --> Repos
    TxSvc --> Repos
    FailLogSvc --> Repos
    AdminDashSvc --> Repos
    ReportSvc --> Repos
    SimBenchSvc --> Repos

    PrimaryPool --> PrimaryDb
    BenchmarkPool --> BenchmarkDb
    Tests["JUnit 5 + MockMvc Test Suite"] -->|"banking_system_test override"| TestDb

    SEC -.-> Logback
    SVC -.-> Logback
    ExHandler -.-> Logback
    Router -.-> Logback
    API -.-> ExHandler
```

## Architectural Guarantees & Security Boundaries

1. **Frontend–Benchmark Isolation:** The React frontend contains no benchmark execution routes, buttons, or `POST /api/simulation/*` calls. [`TransactionSimulationController`](../src/main/java/com/banking/transaction/controller/TransactionSimulationController.java) exposes read-only `GET /api/simulation/benchmarks*` endpoints under `ROLE_ADMIN`, while benchmark execution runs exclusively from the backend terminal via [`BenchmarkCliRunner`](../src/main/java/com/banking/transaction/config/BenchmarkCliRunner.java).
2. **Database Isolation & Safety Guards:**
   - [`DatabaseRoutingDataSource`](../src/main/java/com/banking/transaction/config/DatabaseRoutingDataSource.java) routes queries to `banking_system` by default and switches to `banking_system_benchmark` only inside an explicit [`DatabaseRouteContext`](../src/main/java/com/banking/transaction/config/DatabaseRouteContext.java) `ThreadLocal` scope installed on coordinator and worker threads.
   - [`DatabaseRoutingConfiguration`](../src/main/java/com/banking/transaction/config/DatabaseRoutingConfiguration.java) requires explicit `DB_BENCHMARK_USERNAME` and `DB_BENCHMARK_PASSWORD` credentials whenever a benchmark URL is configured and never falls back to primary credentials.
   - [`PrimaryDatabaseSafetyInitializer`](../src/main/java/com/banking/transaction/config/PrimaryDatabaseSafetyInitializer.java) ensures normal runtime connections target `banking_system`; [`TestDatabaseSafetyInitializer`](../src/test/java/com/banking/transaction/config/TestDatabaseSafetyInitializer.java) ensures automated tests run strictly against `banking_system_test`.
3. **Concurrency, Idempotency & Audit Separation:**
   - [`TransactionService`](../src/main/java/com/banking/transaction/service/TransactionService.java) acquires `PESSIMISTIC_WRITE` row locks in ascending `account_id` order (`Math.min` then `Math.max`) to prevent deadlocks and negative balances.
   - [`CustomerTransactionService`](../src/main/java/com/banking/transaction/service/CustomerTransactionService.java) enforces customer ownership and application/database `idempotency_key` deduplication.
   - [`FailureLoggingService`](../src/main/java/com/banking/transaction/service/FailureLoggingService.java) commits `FAILED` (`transactions` + `failed_transactions` + `transaction_audit_logs`) and business `REJECTED` (`transactions` + `transaction_audit_logs`) outcomes in a separate `REQUIRES_NEW` transaction after financial rollback.
4. **Structured Logging Boundary:** [`JwtAuthenticationFilter`](../src/main/java/com/banking/transaction/config/JwtAuthenticationFilter.java) populates a per-request `MDC` `correlationId`, and services emit structured key-value events configured by [`logback-spring.xml`](../src/main/resources/logback-spring.xml) without logging passwords, hashes, JWTs, or full customer PII.
