# Multi-Threaded Banking Transaction Processing System

A Java-based banking transaction processing system designed to handle concurrent financial operations safely and efficiently. The project uses Spring Boot, MySQL, JPA, and Java concurrency utilities to simulate large-scale banking transactions while maintaining data consistency and preventing balance corruption.

## 1. Project Overview

The system supports essential banking operations such as deposits, withdrawals, and fund transfers. It also includes a multi-threaded transaction simulator capable of processing 50,000+ transactions using configurable worker threads.

The primary objective is to ensure transaction integrity, safe concurrent execution, reliable failure handling, and measurable performance.

## 2. Key Features

- Customer and account management.
- Deposit, withdrawal, and fund transfer operations.
- Multi-threaded transaction processing using Java ExecutorService.
- Configurable worker threads (1, 5, 10, and 20).
- Pessimistic database locking to prevent concurrent balance updates.
- Deterministic account-lock ordering during transfers to reduce deadlock risk.
- Idempotency using unique transaction references.
- Transaction status and failure tracking.
- Structured audit logging with transaction details and execution duration.
- Benchmark result persistence and historical performance records.
- Automated testing using JUnit 5 and Mockito.
- SQL reports and query performance analysis.

## 3. Technology Stack

| Technology | Purpose |
|---|---|
| Java 21 | Backend development |
| Spring Boot 4.2.0 | Application framework |
| Spring Data JPA | Database operations |
| Hibernate | ORM |
| MySQL 8.0 | Relational database |
| Maven | Build and dependency management |
| JUnit 5 | Automated testing |
| Mockito | Unit testing and mocking |
| SLF4J / Logback | Application logging |
| REST APIs | Backend communication |

## 4. Project Architecture

The application follows a layered architecture:

- **Controller Layer:** Exposes REST API endpoints.
- **Service Layer:** Implements banking operations and transaction processing.
- **Repository Layer:** Handles database access using Spring Data JPA.
- **Entity Layer:** Represents database tables.
- **DTO Layer:** Handles API request and response data.
- **Exception Layer:** Manages application-specific exceptions.
- **Configuration Layer:** Contains application configuration and security settings.

## 5. Database Design

Database name: `banking_system`

The project uses the following main tables:

| Table | Description |
|---|---|
| customers | Stores customer information |
| accounts | Stores bank account details and balances |
| transactions | Stores deposit, withdrawal, and transfer records |
| transaction_audit_logs | Stores transaction audit information |
| failed_transactions | Stores failed transaction details |
| simulation_benchmark_results | Stores performance benchmark results |
| benchmark_account_balance_baseline | Stores baseline account balances for controlled benchmark runs |

Database scripts are available in the `database/` directory:

- `schema.sql` – Database table definitions.
- `seed.sql` – Sample customer and account data.
- `indexes.sql` – Database indexes.
- `reports.sql` – Required SQL reporting queries.
- `performance_analysis.md` – Benchmark results and analysis.
- `sql_query_performance_analysis.md` – SQL query execution analysis.

## 6. Concurrency and Transaction Safety

The system uses Java concurrency utilities and database-level locking to safely process simultaneous transactions.

Important mechanisms include:

- `ExecutorService` for managing worker threads.
- `CompletionService` for collecting completed transaction results.
- `ArrayBlockingQueue` for bounded task submission.
- Pessimistic write locking for account balance updates.
- Ordered account locking during fund transfers.
- Database transactions for atomic financial operations.
- Unique transaction references to prevent duplicate processing.

A mandatory concurrency test verifies that when an account has ₹10,000 and two concurrent withdrawals of ₹7,000 and ₹5,000 are attempted, both withdrawals cannot succeed.

## 7. Transaction Simulation and Performance

The simulator supports 50,000 transactions with different worker-thread configurations.

### Benchmark Results

| Worker Threads | Transactions | Successful | Failed | Total Time (ms) | TPS |
|---:|---:|---:|---:|---:|---:|
| 1 | 50,000 | 49,910 | 90 | 569,776 | 87.75 |
| 5 | 50,000 | 49,911 | 89 | 135,599 | 368.73 |
| 10 | 50,000 | 49,909 | 91 | 115,758 | 431.94 |
| 20 | 50,000 | 49,911 | 89 | 118,723 | 421.15 |

**Key Observation:** The highest throughput was achieved with 10 worker threads at approximately 431.94 transactions per second. Increasing the worker count to 20 did not improve throughput, indicating diminishing returns.

All recorded failures in these benchmark runs were categorized as `INSUFFICIENT_BALANCE`.

## 8. Prerequisites

Install the following before running the application:

- Java 21 or later.
- MySQL 8.0 or later.
- Git.
- Maven (optional, as the project includes Maven Wrapper).

## 9. Project Setup

### Step 1: Clone the Repository

```bash
git clone https://github.com/Aashna076/banking-system.git
cd banking-system
```

### Step 2: Configure MySQL

Create the development database:

```sql
CREATE DATABASE banking_system;
```

Execute the database scripts in the following order:

1. `database/schema.sql`
2. `database/seed.sql`
3. `database/indexes.sql`

Run the seed script only on a fresh database because its sample customer and account inserts are not designed for repeated execution.

### Step 3: Configure Environment Variables

The application reads database credentials from environment variables.

**Windows PowerShell:**

```powershell
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = Read-Host "Enter your MySQL password"
```

Optional database URL:

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3306/banking_system"
```

For automated tests, the test database defaults to:

```text
jdbc:mysql://localhost:3306/banking_system_test
```

Create it using:

```sql
CREATE DATABASE banking_system_test;
```

The test configuration uses `create-drop`, so its schema is created and dropped during the test lifecycle.

### Step 4: Run the Application

From the project root:

```powershell
.\mvnw.cmd spring-boot:run
```

The backend starts at:

```text
http://localhost:8080
```

## 10. API Endpoints

### Transaction Simulation

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/simulation/run?totalTransactions=50000&workerThreads=10` | Runs transaction simulation |
| GET | `/api/simulation/benchmarks` | Retrieves saved benchmark results |

Example simulation request:

```http
POST http://localhost:8080/api/simulation/run?totalTransactions=50000&workerThreads=10
```

The simulation API returns benchmark information, including total transactions, successful transactions, failed transactions, execution time, and throughput.

## 11. Running Automated Tests

Run the complete test suite:

```powershell
.\mvnw.cmd clean test
```

Run a specific test class:

```powershell
.\mvnw.cmd -Dtest=TransactionServiceTest test
```

The test suite covers transaction processing, duplicate transaction rejection, concurrent withdrawals, benchmark coordination, account balance reset, and simulation behavior.

## 12. SQL Reports and Performance Analysis

The project includes five SQL reports:

1. Top 10 accounts by transaction volume.
2. Failed transactions grouped by failure reason.
3. Daily transaction amount grouped by transaction type.
4. Accounts with more than a specified number of transactions.
5. Customer transaction history.

Query execution plans and performance observations are documented in:

`database/sql_query_performance_analysis.md`

## 13. Future Enhancements

- React-based frontend for banking operations and benchmark visualization.
- Docker-based application deployment.
- Enhanced monitoring and metrics.
- Distributed coordination for multi-instance benchmark execution.
- Additional integration and load testing.

## 14. Repository

GitHub: https://github.com/Aashna076/banking-system

---

**Project:** Multi-Threaded Banking Transaction Processing System  
**Backend:** Java, Spring Boot, MySQL  
**Build Tool:** Maven