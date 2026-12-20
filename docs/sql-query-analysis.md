# SQL Query Analysis

## Verification status

Read-only `EXPLAIN` output was collected against `banking_system` on MySQL `8.0.43` (`transactions` row count at latest capture: `200,363`; initial pre-Phase-4 baseline capture: `200,361`). The sections below record directly observed access types, keys, estimated row counts, `Extra` flags, and optimization results, followed by archived historical notes consolidated from earlier documentation.

## Observed application query plans

### 1. Locked account lookup

**Application path:** `AccountRepository.findByIdForUpdate`.

**Purpose:** retrieve an account balance and status under a pessimistic write lock before deposit, withdrawal, or transfer updates.

```sql
EXPLAIN
SELECT account_id, application_id, account_number, account_type, balance, created_at, customer_id, status
FROM accounts
WHERE account_id = 1
FOR UPDATE;
```

**Observed plan (`MySQL 8.0.43`, Hibernate entity projection under `PESSIMISTIC_WRITE`):**
- `type`: `const`
- `possible_keys`: `PRIMARY`
- `key`: `PRIMARY` (`key_len`: `8`, `ref`: `const`)
- `rows`: `1`, `filtered`: `100.0`
- `Extra`: `null`
- **Assessment:** Direct primary-key lookup (no table scan). Contention under concurrency comes from `FOR UPDATE` row lock waits rather than scan cost.

### 2. Paged customer transaction history

**Application path:** `TransactionRepository.findByCustomerId` and `findCustomerTransactions`.

**Purpose:** select transactions where either endpoint account belongs to the authenticated customer without double-counting self-transfers.

**Before optimization (`LEFT JOIN ... OR` JPQL):**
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
- `t`: `type = ALL`, `key = null`, `rows = 199,171`, `filtered = 100.0`, `Extra = Using temporary` (**full table scan** on `transactions`)
- `source` / `destination`: `eq_ref` on `PRIMARY`

**After optimization (`UNION ALL` with `:branchLimit`, Phase 1 recipient visibility, self-transfer exclusion, and optional filters in `TransactionRepository.findCustomerTransactionIdsDesc`):**

Representative literal substitutions were used solely for the read-only `EXPLAIN` execution below and do not change the application's parameterized repository query:
- `:customerId` = `1`
- `:transactionType` = `NULL`
- `:status` = `NULL`
- `:reference` = `NULL`
- `:branchLimit` = `10`
- `:pageSize` = `10`
- `:offset` = `0`

```sql
EXPLAIN
SELECT matched.transaction_id
FROM (
    (
        SELECT t1.transaction_id, t1.created_at
        FROM transactions t1
        JOIN accounts a1
          ON a1.account_id = t1.from_account_id
        WHERE a1.customer_id = 1
          AND (NULL IS NULL OR t1.transaction_type = NULL)
          AND (NULL IS NULL OR t1.status = NULL)
          AND (NULL IS NULL OR LOWER(t1.transaction_reference) LIKE CONCAT('%', NULL, '%'))
        ORDER BY t1.created_at DESC, t1.transaction_id DESC
        LIMIT 10
    )
    UNION ALL
    (
        SELECT t2.transaction_id, t2.created_at
        FROM transactions t2
        JOIN accounts a2
          ON a2.account_id = t2.to_account_id
        LEFT JOIN accounts a_from
          ON a_from.account_id = t2.from_account_id
        WHERE a2.customer_id = 1
          AND (t2.transaction_type <> 'TRANSFER' OR t2.status NOT IN ('REJECTED', 'FAILED'))
          AND (a_from.account_id IS NULL OR a_from.customer_id <> 1)
          AND (NULL IS NULL OR t2.transaction_type = NULL)
          AND (NULL IS NULL OR t2.status = NULL)
          AND (NULL IS NULL OR LOWER(t2.transaction_reference) LIKE CONCAT('%', NULL, '%'))
        ORDER BY t2.created_at DESC, t2.transaction_id DESC
        LIMIT 10
    )
) AS matched
ORDER BY matched.created_at DESC, matched.transaction_id DESC
LIMIT 10 OFFSET 0;
```
- `DERIVED` (`a1`): `type = ref`, `possible_keys = PRIMARY,idx_accounts_customer`, `key = idx_accounts_customer` (`key_len = 8`, `ref = const`), `rows = 2`, `filtered = 100.00`, `Extra = Using index; Using temporary; Using filesort`
- `DERIVED` (`t1`): `type = ref`, `possible_keys = idx_transactions_from_account`, `key = idx_transactions_from_account` (`key_len = 9`, `ref = banking_system.a1.account_id`), `rows = 6,224`, `filtered = 100.00`, `Extra = NULL`
- `UNION` (`a2`): `type = ref`, `possible_keys = PRIMARY,idx_accounts_customer`, `key = idx_accounts_customer` (`key_len = 8`, `ref = const`), `rows = 2`, `filtered = 100.00`, `Extra = Using index; Using temporary; Using filesort`
- `UNION` (`t2`): `type = ref`, `possible_keys = idx_transactions_to_account,idx_transactions_status_date`, `key = idx_transactions_to_account` (`key_len = 9`, `ref = banking_system.a2.account_id`), `rows = 6,224`, `filtered = 83.33`, `Extra = Using where`
- `UNION` (`a_from`): `type = eq_ref`, `possible_keys = PRIMARY`, `key = PRIMARY` (`key_len = 8`, `ref = banking_system.t2.from_account_id`), `rows = 1`, `filtered = 100.00`, `Extra = Using where`
- `PRIMARY` (`<derived2>`): `type = ALL`, `rows = 20` (at most `2 * :branchLimit` pre-sorted branch rows), `filtered = 100.00`, `Extra = Using filesort`; no `UNION RESULT` temporary deduplication step is needed because `UNION ALL` combines disjoint branches (`a_from.account_id IS NULL OR a_from.customer_id <> :customerId` prevents double-counting self-transfers, while `t2.transaction_type <> 'TRANSFER' OR t2.status NOT IN ('REJECTED', 'FAILED')` preserves Phase 1 recipient visibility rules). Outer hydration fetches only the page entities with `@EntityGraph(attributePaths = {"fromAccount", "toAccount"})` via `PRIMARY` key.
- **Improvement:** Replaces the full table scan (`type = ALL`, `199,171` rows) on `transactions` with indexed `from_account_id` / `to_account_id` lookups bounded per branch by `:branchLimit`, preserving exact pagination, sorting, filtering, Phase 1 visibility rules, and self-transfer deduplication.

### 3. Reference / existence check

**Application path:** `TransactionRepository.existsByTransactionReference`.

**Purpose:** reject a reused transaction reference; the unique constraint is also the final concurrency guard.

```sql
EXPLAIN
SELECT transaction_id
FROM transactions
WHERE transaction_reference = '<existing_reference>'
LIMIT 1;
```

**Observed plan (`MySQL 8.0.43`):**
- `type`: `const`
- `possible_keys`: `transaction_reference`
- `key`: `transaction_reference` (`key_len`: `202`, `ref`: `const`)
- `rows`: `1`, `filtered`: `100.0`
- `Extra`: `Using index`
- **Assessment:** Covered single-row unique-index lookup.

### 4. Daily status/date report query

**Application path:** `database/reports.sql` (Report 3: Daily transaction amount by type).

```sql
EXPLAIN
SELECT DATE(created_at) AS transaction_date, transaction_type, COUNT(*) AS total_transactions, SUM(amount) AS total_amount
FROM transactions
WHERE status = 'SUCCESS'
GROUP BY DATE(created_at), transaction_type
ORDER BY transaction_date, transaction_type;
```

**Observed plan (`MySQL 8.0.43`):**
- `type`: `ref`
- `possible_keys`: `idx_transactions_status_date`
- `key`: `idx_transactions_status_date` (`key_len`: `1`, `ref`: `const`)
- `rows`: `99,586`, `filtered`: `100.0`
- `Extra`: `Using index condition; Using temporary; Using filesort`
- **Assessment:** Uses the leading `status` column of `idx_transactions_status_date`; `Using temporary; Using filesort` is required for `GROUP BY DATE(created_at), transaction_type ORDER BY transaction_date, transaction_type` because `DATE(created_at)` wraps `created_at` in a function.

### 5. Implemented Admin SQL Reports (`AdminReportService` / `TransactionRepository`)

The five Admin Panel reports (`/api/admin/reports/**`) preserve database isolation (`banking_system` in runtime, `banking_system_test` in automated tests) without adding DDL migrations or redundant indexes:

- **Report 1 (`findTopAccountsByTransactionVolume`):** Pre-aggregates `from_account_id` and non-self `to_account_id` (`from_account_id IS NULL OR to_account_id <> from_account_id`) per `account_id` for `status = 'SUCCESS'` before joining `UNION ALL`, sorting top-N with deterministic tie-breakers (`total_transactions DESC, total_amount DESC, account_id ASC`), and joining `accounts`/`customers` only for those N rows. It preserves the same `SUCCESS` ranking metric as `database/reports.sql` Report 1 while replacing `UNION` with disjoint `UNION ALL`, enforcing deterministic tie-breakers instead of relying on arbitrary tie ordering, and returning joined account/customer metadata.
- **Report 2 (`countFailedTransactionsGroupedByReason` / `findFailedTransactionsGroupedByReasonPaged`):** Queries canonical `transactions` with `WHERE t.status IN ('FAILED', 'REJECTED')` and `LEFT JOIN failed_transactions` (`transaction_id UNIQUE` — `eq_ref`, `1` row per failure), grouping by `(status, resolved_category, resolved_reason)` with `LIMIT :pageSize OFFSET :offset` and matching count query. Uses `idx_transactions_status_date` (`type = range`, ~`385` estimated rows in `banking_system`) and resolves blank/null reasons to `'Unspecified reason'` without multiplying audit-log rows.
- **Report 3 (`countDailyTransactionSummary` / `findDailyTransactionSummaryPaged`):** Uses a half-open timestamp window (`t.created_at >= :startTimestamp AND t.created_at < :endExclusiveTimestamp`) rather than `DATE()` in `WHERE` so narrow date ranges leverage `idx_transactions_status_date`, applying `LIMIT :pageSize OFFSET :offset` after grouping by `(DATE(created_at), transaction_type)` with matching count query and counting each `TRANSFER` row once.
- **Report 4 (`countAccountsAboveTransactionThreshold` / `findAccountsAboveTransactionThresholdPaged`):** Reuses the disjoint endpoint pre-aggregation before `UNION ALL` + `GROUP BY per_role.account_id HAVING SUM(per_role.tx_count) > :minTransactions`, sorting and slicing `LIMIT :pageSize OFFSET :offset` before joining `accounts` and `customers` so non-page rows are never joined.
- **Report 5 (`CustomerRepository.searchForReports` & `findCustomerTransactions`):** Bounds customer lookup to `Pageable` (default `20`, max `50`) and delegates history queries to the Phase 4 `UNION ALL` + `:branchLimit` keyset-bounded implementation with `@EntityGraph` account hydration.

---

## 6. Archived Historical Query Observations (Reference Only)

> **Historical Note:** The summary below consolidates unique pre-audit observations originally recorded in earlier project documentation against a `~248`-row dataset. Current verified `EXPLAIN` behavior is documented in Sections 1–5 above.

- **Pre-optimization Customer History (`OR` join across `from_account_id` / `to_account_id`):** Early `EXPLAIN ANALYZE` profiling confirmed that customer and account lookups already used `PRIMARY` and `idx_accounts_customer`, while the `OR` join forced a `type = ALL` table scan (`Range checked for each record`) and `DISTINCT` temporary deduplication (~`0.334–0.336 ms` on `248` rows; degrading to `199,171` examined rows as the ledger grew to `200k+` rows). This directly motivated the current disjoint `UNION ALL` + `:branchLimit` rewrite in `TransactionRepository`.
- **Early Aggregation Benchmarks (`EXPLAIN ANALYZE` on `~224` rows):** Top 10 Accounts (~`1.09 ms`, `32` temporary rows) and Daily Transaction Summary (~`0.608 ms`, `7` rows) both leveraged `idx_transactions_status_date` (`type = ref`) with temporary-table grouping and sorting.
- **Confirmed Index Coverage:** `idx_accounts_customer`, `idx_transactions_from_account`, `idx_transactions_to_account`, and `idx_transactions_status_date` remain the foundational indexes supporting customer lookups, ledger history, and reporting.
