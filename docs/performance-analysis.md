# Multi-Threaded Performance Analysis

This document consolidates the verified 50,000-transaction multi-threaded benchmark measurements, observed database bottlenecks, CLI execution procedure, and archived historical benchmark notes.

---

## 1. Verified 50,000-Transaction Benchmark Results (`2026-12-10`)

All four assignment configurations were executed sequentially via the backend-only CLI runner (`BenchmarkCliRunner`) against the isolated **`banking_system_benchmark`** catalog on **MySQL `8.0.43`** (Workload Seed: `20261130`, Java 21, Spring Boot).

### Pre-Execution Isolation & Fixture Verification
- Confirmed `banking_system_benchmark` contains only the 8 benchmark tables (no `users` table), 2 synthetic `ACTIVE` `SAVINGS` accounts (`BENCH000001`, `BENCH000002`) owned by `benchmark-customer@example.test`, and 2 matching `10000.00` rows in `benchmark_account_balance_baseline` with `0` orphaned baselines.
- Confirmed `DatabaseRoutingDataSource` and `BenchmarkCoordinatorService` reset only benchmark account balances to `10000.00` from `benchmark_account_balance_baseline` before every run and route all benchmark SQL exclusively to `banking_system_benchmark`.
- **Historical `2026-12-10` Primary Snapshot:** During the four benchmark runs on `2026-12-10`, `banking_system` recorded `36` customers, `36` accounts, `200,361` transactions, `266,546` audit logs, `383` failed transactions, and a total primary balance of `₹238,849.34` without any benchmark writes.
- **Current Audited Primary Snapshot (`2026-12-19`):** Following subsequent `2026-12-18` UI runtime activity, `banking_system` holds `38` customers, `37` accounts, `200,363` transactions, `266,548` audit logs, `383` failed transactions (`3` rejected), and a total primary balance of `₹248,849.34`.

### Measured Throughput & Failure Counts

`Successful + Failed = 50,000` verified on every run:

| Worker Threads | Run ID | Total | Successful | Failed | Execution Time | TPS |
|---:|---|---:|---:|---:|---:|---:|
| 1 | `f2075857-aa02-4d4d-902a-0fc8625fc4b8` | 50,000 | 49,833 | 167 | 443,326 ms (443.33 s) | 112.78 |
| 5 | `e9243216-22e4-4ee9-994b-f102b3f20ccb` | 50,000 | 49,750 | 250 | 282,363 ms (282.36 s) | 177.08 |
| 10 | `0113d9a8-7b35-47d1-8e7f-4b940e77f6cc` | 50,000 | 49,679 | 321 | 217,685 ms (217.69 s) | 229.69 |
| 20 | `f1d1a7e7-36b5-44ae-ba8d-fe2b3aa5345f` | 50,000 | 49,722 | 278 | 211,835 ms (211.84 s) | 236.03 |

### Observed Database Bottlenecks
1. **Row-Lock Contention on 2 Benchmark Accounts:** All 50,000 simulated deposits, withdrawals, and transfers contend for `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) row locks on the same 2 synthetic rows (`BENCH000001`, `BENCH000002`), serializing overlapping updates.
2. **Diminishing Scaling Between 10 and 20 Workers (`229.69` → `236.03 TPS`):** `banking-benchmark-pool` uses HikariCP's default `maximumPoolSize` (`10`), so 20 worker threads contend for 10 JDBC connections in addition to MySQL row locks.
3. **Transient InnoDB Deadlocks Under High Concurrency (`SQLState 40001 / ErrorCode 1213`):** With 5, 10, and 20 workers, occasional InnoDB lock-graph deadlocks (`Deadlock found when trying to get lock`) were caught, rolled back cleanly, and recorded in `failed_transactions` with `error_category = PROCESSING_ERROR` alongside `INSUFFICIENT_BALANCE` rejections while preserving non-negative balances.
4. **InnoDB Commit Durability Overhead:** Every transaction commits synchronously (`transactions`, `accounts`, `transaction_audit_logs`), bounding single-writer throughput to `112.78 TPS` on local MySQL 8.0.43.

---

## 2. How to Run Benchmarks (Backend-Only Terminal CLI)

Benchmark execution is disabled in the React UI and exposed strictly through `BenchmarkCliRunner` in Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--app.benchmark.run=true --app.benchmark.transactions=50000 --app.benchmark.workers=1"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--app.benchmark.run=true --app.benchmark.transactions=50000 --app.benchmark.workers=5"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--app.benchmark.run=true --app.benchmark.transactions=50000 --app.benchmark.workers=10"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--app.benchmark.run=true --app.benchmark.transactions=50000 --app.benchmark.workers=20"
```

Benchmark runs require `DB_BENCHMARK_URL` (pointing strictly to `banking_system_benchmark`), `DB_BENCHMARK_USERNAME`, and `DB_BENCHMARK_PASSWORD` to be configured explicitly, and invoke `BenchmarkExecutionGate` so normal interactive web transactions pause while baselines reset and benchmarks run.

---

## 3. Archived Historical Benchmark Notes (Reference Only)

> **Historical Note (Not Independently Verifiable):** The metrics below were preserved from earlier pre-audit project documentation before the `2026-12-10` verification runs above. Those four runs are not present in `banking_system_benchmark.simulation_benchmark_results` (so they cannot be independently verified against database records or logs), and must not be presented as the latest measured benchmark results.

| Worker Threads | Total Transactions | Successful | Failed (`INSUFFICIENT_BALANCE`) | Execution Time | Historical TPS |
|---:|---:|---:|---:|---:|---:|
| 1 | 50,000 | 49,910 | 90 | 569,776 ms (~9.50 min) | 87.75 |
| 5 | 50,000 | 49,911 | 89 | 135,599 ms (~2.26 min) | 368.73 |
| 10 | 50,000 | 49,909 | 91 | 115,758 ms (~1.93 min) | 431.94 |
| 20 | 50,000 | 49,911 | 89 | 118,723 ms (~1.98 min) | 421.15 |

Key qualitative takeaway retained from the earlier notes: moving from `1` worker to `5`–`10` workers yielded the largest concurrency speedup (>99.8% completion rate), while scaling to `20` workers plateaued/regressed slightly (`1.93` min vs `1.98` min) due to database row-lock and connection-pool contention.
