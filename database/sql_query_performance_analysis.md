
# Historical SQL Query Performance Notes

> **Verification warning:** The plans, row counts, index choices, and timings
> below are archived claims from older project documentation. They were not
> reproduced during this audit and are not current verified results. See the
> canonical [`docs/sql-query-analysis.md`](../docs/sql-query-analysis.md) for
> current status and safe verification steps.

## 1. Overview

This archived document contains earlier notes about three SQL reports and
purported MySQL EXPLAIN and EXPLAIN ANALYZE output.

The objective is to:
- Understand query execution plans.
- Identify indexes used by MySQL.
- Analyze estimated and actual rows.
- Measure actual query execution time.
- Identify performance bottlenecks.
- Suggest possible optimizations.

Database: banking_system  
Database Engine: MySQL 8.0.43

---

## 2. Query 1: Top 10 Accounts by Transaction Volume

### Purpose

This query identifies the top 10 accounts based on successful
transaction volume. It considers both sender and receiver accounts.

### EXPLAIN Analysis

The execution plan showed:

- Transactions table accessed using index-based lookup.
- Selected index: idx_transactions_status_date.
- Access type for transaction branches: ref.
- Estimated rows: 224 per branch.
- The outer derived result uses a temporary table.
- Sorting is performed on total_transactions in descending order.

### EXPLAIN ANALYZE Results

| Metric | Observed Result |
|---|---|
| Actual execution time | Approximately 1.09 ms |
| Actual output rows | 10 |
| Loops | 1 |
| Temporary result rows | 32 |
| Sorting | total_transactions DESC |

### Observations

The status/date index helps MySQL filter successful
transactions. The derived result is grouped by account ID,
sorted by transaction count, and limited to 10 records.

### Optimization Opportunity

For larger datasets, query performance can be evaluated by
checking the cost of grouping and sorting. Additional indexes
should only be introduced after measuring their impact.

---

## 3. Query 2: Daily Transaction Amount by Type

### Purpose

This query calculates the number and total amount of successful
transactions for each transaction type on a daily basis.

### EXPLAIN Analysis

The execution plan showed:

- Table accessed: transactions.
- Access type: ref.
- Selected index: idx_transactions_status_date.
- Estimated rows: 224.
- Extra information included Using index condition.

### EXPLAIN ANALYZE Results

| Operation | Observed Actual Time |
|---|---|
| Aggregate using temporary table | Approximately 0.558 ms |
| Table scan on temporary result | Approximately 0.559 ms |
| Final sorting | Approximately 0.608 ms |

Additional observations:

- Actual output rows: 7
- Loops: 1
- Temporary table aggregation was performed.
- Results were sorted by transaction date and transaction type.

### Observations

The status/date index supports filtering successful transactions.
MySQL uses temporary aggregation to calculate daily transaction
counts and amounts, followed by sorting.

### Optimization Opportunity

For larger datasets, generated columns or alternative indexing
strategies for frequently used date-based grouping can be evaluated.
Any change should be tested against the existing query plan.

---

## 4. Query 3: Complete Customer Transaction History

### Purpose

This query retrieves the complete transaction history of a
customer, including transactions where the customer is either
the sender or receiver.

### EXPLAIN Analysis

The execution plan showed:

| Table | Access Type | Selected Index | Estimated Rows |
|---|---|---|---|
| customers | const | PRIMARY | 1 |
| accounts | ref | idx_accounts_customer | 2 |
| transactions | ALL | None | 248 |

Additional observations:

- Customer lookup uses the primary key.
- Account lookup uses idx_accounts_customer.
- Transactions table uses a full table scan.
- MySQL reports Range checked for each record.

### EXPLAIN ANALYZE Results

| Operation | Observed Actual Time |
|---|---|
| Temporary table with deduplication | Approximately 0.28 ms |
| Table scan on temporary result | Approximately 0.28 ms |
| Final sorting | Approximately 0.334–0.336 ms |

Additional observations:

- Actual output rows: 29
- Loops: 1
- DISTINCT requires deduplication.
- Results are sorted by created_at in descending order.

### Observations

The customer and account indexes are being used successfully.
However, the transactions table is scanned because of the OR
condition used to match sender and receiver account IDs.

### Optimization Opportunity

The OR join condition can be evaluated for replacement with
separate sender and receiver lookups combined using UNION ALL.
Care must be taken to avoid duplicate transaction records when
both accounts belong to the same customer.

---

## 5. Performance Summary

The following values were observed in the current database
during EXPLAIN ANALYZE execution.

| Query | Actual Execution Time | Actual Rows |
|---|---:|---:|
| Top 10 Accounts | ~1.09 ms | 10 |
| Daily Transaction Summary | ~0.608 ms | 7 |
| Customer Transaction History | ~0.336 ms | 29 |

Note: These timings represent the observed execution of the
current dataset and are not guaranteed performance values
for larger production workloads.

---

## 6. Index Usage Summary

The following existing indexes were relevant to the analyzed queries:

| Index | Purpose |
|---|---|
| idx_accounts_customer | Customer account lookup |
| idx_transactions_from_account | Sender account lookup |
| idx_transactions_to_account | Receiver account lookup |
| idx_transactions_status_date | Transaction status and date filtering |

The analysis confirms that MySQL uses the customer and
status/date indexes in the relevant execution plans.

However, the customer history query still performs a full
transactions table scan.

---

## 7. Conclusion

EXPLAIN and EXPLAIN ANALYZE were used to study three important
SQL reports in the banking transaction processing system.

The analysis demonstrated:

1. Existing indexes help improve transaction filtering and
   customer account lookup.
2. Temporary tables are used for aggregation and deduplication.
3. Sorting is required for ordered report results.
4. The customer transaction history query has an opportunity
   for optimization because of its OR join condition.
5. Actual execution times and row counts provide useful
   information for evaluating query performance.

Further performance testing should be performed with larger
transaction datasets to evaluate scalability and identify
additional database bottlenecks.
