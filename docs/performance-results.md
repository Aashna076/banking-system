# Multi-Threaded Performance Results

## Current run status: not executed

No 50,000-transaction benchmark was started during this audit. A read-only
check connected to `banking_system_benchmark` on MySQL 8.0.43 and found the
expected eight benchmark tables, two account rows, and two baseline rows. The
accounts were no longer at the original seed balance. The benchmark service
is designed to restore them from baseline, but the subsequent read-only check
of fixture ownership, account state, baseline coverage, and unexpected rows
did not return within the bounded verification window. The check was stopped
before any benchmark operation. Because fixture integrity could not be fully
confirmed, the run was not safe to authorize.

The primary `banking_system` database was not used for benchmark work. No
benchmark records, balances, times, throughput, pool statistics, lock waits,
or failure counts are fabricated here. Historical values in
[`database/performance_analysis.md`](../database/performance_analysis.md) are
not verified for this worktree and are not current results.

## Required comparison

All four rows are intentionally reported as not run; the target workload is
50,000 transactions per run with the same seed and benchmark baseline.

| Worker threads | Total transactions | Execution time | Successful | Failed | TPS | Pool/lock observations |
|---:|---:|---:|---:|---:|---:|---|
| 1 | Not run | Not measured | Not measured | Not measured | Not measured | Not measured |
| 5 | Not run | Not measured | Not measured | Not measured | Not measured | Not measured |
| 10 | Not run | Not measured | Not measured | Not measured | Not measured | Not measured |
| 20 | Not run | Not measured | Not measured | Not measured | Not measured | Not measured |

The application TPS calculation now follows
`total processed transactions / elapsed seconds`; no TPS value is available
until an actual run completes. There is no measured diminishing-returns
evidence from this audit. Hikari pool sizing, database lock waits, storage I/O,
and worker coordination remain areas to observe rather than confirmed causes.

## Exact prerequisites to continue

1. Re-run read-only fixture checks against `banking_system_benchmark`; verify
   the eight expected tables, exactly two synthetic fixture accounts,
   expected customer ownership, ACTIVE SAVINGS state, exactly two matching
   `10000.00` baselines, no missing/orphan baselines, and no other account
   rows. Current account balances may differ because the coordinator resets
   them from the baseline; do not change baseline values.
2. Confirm benchmark credentials point only to the separate
   `banking_system_benchmark` catalog and that the application can acquire its
   pool connection. Never point benchmark configuration at `banking_system`.
3. If all checks pass, use the existing admin-only benchmark coordinator and
   run 50,000 transactions at 1, 5, 10, and 20 workers sequentially. The
   coordinator restores the benchmark accounts before each run and persists
   result history; retain previous rows.
4. Record the returned total, success/failure counts, wall time and TPS for
   each run. Capture Hikari pool metrics and MySQL lock-wait/row-lock evidence
   separately before attributing scaling limits.

The API is
`POST /api/simulation/run?totalTransactions=50000&workerThreads=<1|5|10|20>`.
It requires the `ADMIN` role and a fully verified benchmark environment.
