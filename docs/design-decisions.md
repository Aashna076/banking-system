# Design Decisions

These notes describe the current implementation; they are not a proposal to
replace it.

## Transaction boundaries and balance safety

`TransactionService.deposit`, `withdraw`, and `transfer` are
`@Transactional`. Account balance changes, the successful transaction ledger
row, and its audit row are committed together. An exception rolls back those
changes. The application validates that amounts are positive and fit the
`DECIMAL(15,2)` balance range. Withdrawals/transfers check available funds
while holding the account lock; the database also has a nonnegative-balance
check constraint. These safeguards prevent partial ledger writes and
negative balances during normal execution.

`FailureLoggingService` writes business rejections or processing failures in a
separate `REQUIRES_NEW` transaction after the financial transaction has
rolled back. It records the failed/rejected transaction and audit details
without committing an unsuccessful balance mutation. The simulator classifies
each returned operation as successful or failed and retains the configured
workload size in its aggregate result.

## Locking and deadlock avoidance

`AccountRepository.findByIdForUpdate` uses `PESSIMISTIC_WRITE`; the database
holds the row lock until the transaction completes. Transfers sort the two
account IDs and lock them in ascending order, regardless of transfer
direction. This deterministic ordering reduces cyclic lock acquisition and
lost updates when concurrent transfers touch the same accounts.

## Idempotency and unique references

Customer transaction requests require an idempotency key. Before processing,
`CustomerTransactionService` looks up the key and replays a prior successful
response only when operation, amount, and account IDs match. Reuse for
different request data is rejected. The database unique constraint on
`transactions.idempotency_key` closes the concurrent-retry race; the service
re-reads the winning row after a uniqueness conflict.

Transaction references are generated from UUIDs and checked before use, with
bounded retries. The unique database constraint on `transaction_reference`
remains the final guard against collision. Benchmark rows use a run UUID plus
instruction number for references and a run-scoped unique idempotency key.

## Indexes and query access

`database/indexes.sql` documents indexes for customer account lookup, source
and destination transaction history, status/date reports, and audit history by
transaction or account. Primary/unique keys support identity and idempotency
lookups; foreign keys support relationships. Indexes improve filtering and
joins at the cost of storage and write work. Existing schemas need a reviewed
migration; `CREATE TABLE IF NOT EXISTS` does not add indexes or columns to an
already-created table. Current execution plans have not been independently
verified; see [SQL query analysis](./sql-query-analysis.md).

## Worker management and benchmark isolation

`TransactionSimulatorService` uses a fixed-size `ThreadPoolExecutor`, with a
bounded queue of 1,000 and allowed worker counts from 1 to 20. It submits and
drains bounded batches through an `ExecutorCompletionService`, then shuts down
and waits for worker termination. `BenchmarkCoordinatorService` serializes
benchmark runs with a lock and gates normal transactions while it restores
balances and runs the workload.

The benchmark uses a separate Hikari pool and the
`banking_system_benchmark` catalog. The datasource validates its JDBC catalog
and requires independent benchmark credentials; it never falls back to the
primary credentials or datasource. `DatabaseRouteContext` is set at the
coordinator and independently within each worker task. The coordinator resets
only accounts in the benchmark database using the separately stored baseline.
No benchmark workload may use `banking_system`.

## Pool limits and observed performance

Both pools use HikariCP. No pool-size tuning is committed in the checked-in
configuration; Hikari defaults apply unless deployment configuration
overrides them. Worker counts above available database connections can wait
for connections, but that is a potential limit, not a measured bottleneck in
this audit. Hibernate SQL console output is disabled in the default application
configuration to avoid per-statement logging overhead during benchmarks.
Successful benchmark transaction events remain DEBUG-only. The required
four-run benchmark was not performed because the
fixture relationship/state verification did not complete; no measured pool
contention, lock wait, I/O bottleneck, or scaling claim is made. See
[performance results](./performance-results.md).
