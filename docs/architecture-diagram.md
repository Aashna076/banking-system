# System Architecture

This diagram follows the existing application classes and configured database
routing. Benchmark requests are admin-only. Normal customer/admin data uses the
primary datasource; benchmark service work uses the separately configured
benchmark datasource.

```mermaid
flowchart LR
    Browser["React + Vite browser app"]
    Routes["React Router pages and protected routes"]
    AuthApi["AuthController"]
    JwtFilter["JWT filter + Spring Security role authorization"]
    JwtService["AuthService / JwtService"]
    Controllers["Customer, Admin, Account Application REST controllers"]
    SimulationApi["TransactionSimulationController"]

    CustomerServices["Customer transaction / dashboard / account services"]
    AdminServices["Admin dashboard / account application services"]
    TxServices["TransactionExecutionService + TransactionService"]
    Repositories["Spring Data JPA repositories"]

    Coordinator["BenchmarkCoordinatorService"]
    Gate["BenchmarkExecutionGate"]
    Workers["Bounded ThreadPoolExecutor<br/>max 20 workers; queue 1,000"]
    TaskContext["DatabaseRouteContext per worker task"]
    Simulator["TransactionSimulatorService"]

    Router["DatabaseRoutingDataSource"]
    PrimaryPool["Primary Hikari connection pool"]
    BenchmarkPool["Benchmark Hikari connection pool"]
    PrimaryDb[("banking_system")]
    BenchmarkDb[("banking_system_benchmark")]

    Browser --> Routes
    Routes -->|"REST + Bearer JWT"| JwtFilter
    JwtFilter --> AuthApi
    JwtFilter --> Controllers
    JwtFilter --> SimulationApi
    AuthApi --> JwtService
    JwtService --> Repositories
    Controllers --> CustomerServices
    Controllers --> AdminServices
    CustomerServices --> TxServices
    TxServices --> Gate
    CustomerServices --> Repositories
    AdminServices --> Repositories
    Repositories --> Router

    SimulationApi --> Coordinator
    Coordinator --> Gate
    Coordinator --> Simulator
    Coordinator -->|"serializes benchmark runs"| Workers
    Simulator --> Workers
    Workers --> TaskContext
    TaskContext --> TxServices
    TaskContext --> Router
    Coordinator --> Router

    Router --> PrimaryPool
    Router -->|"BENCHMARK route only"| BenchmarkPool
    PrimaryPool --> PrimaryDb
    BenchmarkPool --> BenchmarkDb
```

`DatabaseRoutingDataSource` defaults to the primary pool. Benchmark routing is
enabled in a scoped `ThreadLocal`; each executor task installs and closes its
own benchmark scope because thread-local state is not inherited safely across
worker threads. The coordinator verifies the benchmark catalog before any
benchmark reset or simulation. Spring Security requires `ADMIN` for
`/api/simulation/**`; customer endpoints derive the customer identity from the
authenticated principal.
