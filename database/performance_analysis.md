# Historical Banking Transaction System Performance Notes

> **Verification warning:** This file preserves performance figures from older
> project documentation. They were not reproduced against the current
> worktree/database during this audit and must not be presented as current
> verified benchmark results. The canonical current status and safe rerun
> prerequisites are in [`docs/performance-results.md`](../docs/performance-results.md).

## 1. Overview

This archived document presents the performance analysis previously recorded
for the Multi-Threaded Banking Transaction Processing System.

The system was tested with 50,000 simulated banking transactions using different worker-thread configurations to evaluate execution time, throughput, transaction success rate, and concurrency performance.

## 2. Test Configuration

| Parameter | Configuration |
|---|---|
| Programming Language | Java 21 |
| Framework | Spring Boot |
| Database | MySQL 8.0.43 |
| Build Tool | Maven |
| Total Transactions | 50,000 per benchmark |
| Worker Thread Configurations | 1, 5, 10, 20 |
| Workload Seed | 20261130 |
| Execution Environment | Local machine |

## 3. Benchmark Results

The following values were recorded in the older documentation; their source
run history was not independently verified in this audit.

| Worker Threads | Total Transactions | Successful | Failed | Execution Time (ms) | TPS |
|---:|---:|---:|---:|---:|---:|
| 1 | 50,000 | 49,910 | 90 | 569,776 | 87.75 |
| 5 | 50,000 | 49,911 | 89 | 135,599 | 368.73 |
| 10 | 50,000 | 49,909 | 91 | 115,758 | 431.94 |
| 20 | 50,000 | 49,911 | 89 | 118,723 | 421.15 |

## 4. Execution Time Comparison

| Worker Threads | Execution Time |
|---:|---:|
| 1 | 9.50 minutes |
| 5 | 2.26 minutes |
| 10 | 1.93 minutes |
| 20 | 1.98 minutes |

The 10-worker configuration achieved the lowest execution time.

## 5. Throughput Analysis

Throughput represents the number of transactions processed per second.

- 1 worker: 87.75 TPS
- 5 workers: 368.73 TPS
- 10 workers: 431.94 TPS
- 20 workers: 421.15 TPS

The highest throughput was achieved with 10 worker threads.

The throughput increased significantly when moving from 1 to 5 workers and improved further with 10 workers.

However, increasing the worker count from 10 to 20 did not improve throughput.

## 6. Failure Analysis

All four benchmark executions were analysed using the failed_transactions table.

| Worker Threads | Failed Transactions | Failure Category |
|---:|---:|---|
| 1 | 90 | INSUFFICIENT_BALANCE |
| 5 | 89 | INSUFFICIENT_BALANCE |
| 10 | 91 | INSUFFICIENT_BALANCE |
| 20 | 89 | INSUFFICIENT_BALANCE |

All recorded failures were caused by insufficient account balances.

These failures represent expected business-rule rejections rather than unexpected technical errors.

The system correctly prevented withdrawals and transfers when the source account did not have sufficient funds.

No other failure category was recorded in these benchmark runs.

## 7. Performance Observations

1. Single-threaded execution was the slowest configuration, taking approximately 9.50 minutes.

2. Increasing the worker count to 5 significantly improved performance.

3. The 10-worker configuration achieved the best performance with 431.94 transactions per second.

4. Increasing the worker count from 10 to 20 resulted in a small performance reduction.

5. The 20-worker configuration processed the workload in approximately 1.98 minutes, compared with 1.93 minutes using 10 workers.

6. All four configurations successfully processed more than 99.8% of the transactions.

7. All recorded failures were due to insufficient balances, demonstrating that the business validation rules were enforced during concurrent execution.

## 8. Scalability and Bottleneck Analysis

The benchmark results indicate that adding worker threads improves throughput up to a certain point.

The 10-worker configuration provided the best balance between concurrency and execution time.

The slight reduction in throughput with 20 workers suggests diminishing returns.

Possible factors that should be investigated include:

- Database connection-pool contention.
- Pessimistic account-lock contention.
- Database transaction overhead.
- Thread scheduling and context-switching overhead.
- Concurrent database writes.

These are potential explanations, not confirmed bottlenecks. Further profiling would be required to identify the exact cause.

## 9. Conclusion

The Multi-Threaded Banking Transaction Processing System successfully processed 50,000 simulated transactions under all four worker-thread configurations.

The best observed performance was achieved using 10 worker threads, with:

- Total transactions: 50,000
- Successful transactions: 49,909
- Failed transactions: 91
- Execution time: 115,758 milliseconds
- Throughput: 431.94 transactions per second

The results demonstrate effective concurrent transaction processing, database-backed benchmark recording, and business-rule validation.

Based on the measured results, 10 worker threads provided the best performance among the tested configurations.

## 10. Benchmark Reproducibility

All four benchmark executions used the same workload seed (20261130) and 50,000 transaction instructions.

Each benchmark was executed separately, and the system restored account balances from the benchmark baseline before starting the next run.

Benchmark results were successfully persisted in the simulation_benchmark_results table and retrieved through the REST API.

