# SQL Query Analysis

## Verification status

Current `EXPLAIN` output has **not** been collected, so this document makes no
claim about actual execution plans, estimated rows, timings, or observed index
use. The local MySQL 8.0.43 service and benchmark catalog were reachable for
an initial read-only check. A follow-up benchmark fixture verification query
did not return output after more than two minutes and was stopped. A
read-only primary-database `EXPLAIN` command for the three application queries
below also did not return output within 30 seconds and was stopped. No SQL
report execution result was obtained.

The older
[`database/sql_query_performance_analysis.md`](../database/sql_query_performance_analysis.md)
contains historical observations that were not independently reproduced.
Treat its row counts, index selection, and timings as unverified, not as the
current plan.

## Application queries to analyze

The following statements correspond to important repository paths. Run each
`EXPLAIN` after confirming the selected catalog is `banking_system`. These
statements are read-only; the locking query is shown as an EXPLAIN and was not
executed as a locking read.

### 1. Locked account lookup

**Application path:** `AccountRepository.findByIdForUpdate`.

**Purpose:** retrieve an account balance under a pessimistic write lock before
deposit, withdrawal, or transfer updates.

```sql
EXPLAIN
SELECT account_id, balance
FROM accounts
WHERE account_id = 1
FOR UPDATE;
```

**Plan observations:** not available in this audit. The primary key is the
expected candidate for the equality lookup; verify the chosen key and estimated
rows in the actual output. The locking read can still wait on a concurrently
held account row even when the lookup uses the primary key.

### 2. Paged customer transaction history

**Application path:** `TransactionRepository.findByCustomerId` and
`findCustomerTransactions`.

**Purpose:** select transactions where either endpoint account belongs to the
authenticated customer. The repository also runs a `COUNT(DISTINCT t)` query
for pagination.

```sql
EXPLAIN
SELECT DISTINCT t.transaction_id
FROM transactions t
LEFT JOIN accounts source
       ON source.account_id = t.from_account_id
LEFT JOIN customers source_customer
       ON source_customer.customer_id = source.customer_id
LEFT JOIN accounts destination
       ON destination.account_id = t.to_account_id
LEFT JOIN customers destination_customer
       ON destination_customer.customer_id = destination.customer_id
WHERE source_customer.customer_id = 1
   OR destination_customer.customer_id = 1;
```

**Plan observations:** not available in this audit. Check use of
`idx_transactions_from_account`, `idx_transactions_to_account`, and
`idx_accounts_customer`, along with join order, estimated rows, and full scans.
The `OR` across both account roles and `DISTINCT` may require broader scans or
deduplication. A `UNION` over separate source/destination lookups is a
candidate optimization, but compare its plan and pagination/count semantics
before changing the application query.

### 3. Idempotency/reference existence check

**Application path:** `TransactionRepository.existsByTransactionReference`,
used before transaction creation/reference retries.

**Purpose:** reject a reused transaction reference; the unique constraint is
also the final concurrency guard.

```sql
EXPLAIN
SELECT transaction_id
FROM transactions
WHERE transaction_reference = 'EXPLAIN-PROBE-NOT-A-REAL-REFERENCE'
LIMIT 1;
```

**Plan observations:** not available in this audit. Verify that the unique
`transaction_reference` index is the selected key and that estimated rows are
selective. A scan would indicate that the expected unique constraint/index is
missing from the existing database schema.

## Recording real results

For each query, capture the MySQL version and raw `EXPLAIN` rows. Document the
chosen key, access type, estimated rows, `Extra` values, full scans, and
temporary/sort operations. Do not copy historical timings or expected index
candidates into the observed-results column. `EXPLAIN ANALYZE` executes the
SELECT; use it only after confirming the target catalog and reviewing the
query's impact on the live dataset.
