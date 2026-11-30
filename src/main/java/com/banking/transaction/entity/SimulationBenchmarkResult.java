
package com.banking.transaction.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "simulation_benchmark_results",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_simulation_benchmark_run_id",
            columnNames = "run_id"
        )
    }
)
public class SimulationBenchmarkResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "run_id", nullable = false, length = 36)
    private String runId;

    @Column(name = "workload_seed", nullable = false)
    private long workloadSeed;

    @Column(name = "total_transactions", nullable = false)
    private int totalTransactions;

    @Column(name = "worker_threads", nullable = false)
    private int workerThreads;

    @Column(name = "successful_transactions", nullable = false)
    private long successfulTransactions;

    @Column(name = "failed_transactions", nullable = false)
    private long failedTransactions;

    @Column(name = "total_time_ms", nullable = false)
    private long totalTimeMillis;

    @Column(
        name = "transactions_per_second",
        nullable = false
    )
    private double transactionsPerSecond;

    @Column(
        name = "created_at",
        insertable = false,
        updatable = false
    )
    private LocalDateTime createdAt;

    public SimulationBenchmarkResult() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getRunId() {
        return runId;
    }

    public void setRunId(String runId) {
        this.runId = runId;
    }

    public long getWorkloadSeed() {
        return workloadSeed;
    }

    public void setWorkloadSeed(long workloadSeed) {
        this.workloadSeed = workloadSeed;
    }

    public int getTotalTransactions() {
        return totalTransactions;
    }

    public void setTotalTransactions(int totalTransactions) {
        this.totalTransactions = totalTransactions;
    }

    public int getWorkerThreads() {
        return workerThreads;
    }

    public void setWorkerThreads(int workerThreads) {
        this.workerThreads = workerThreads;
    }

    public long getSuccessfulTransactions() {
        return successfulTransactions;
    }

    public void setSuccessfulTransactions(long successfulTransactions) {
        this.successfulTransactions = successfulTransactions;
    }

    public long getFailedTransactions() {
        return failedTransactions;
    }

    public void setFailedTransactions(long failedTransactions) {
        this.failedTransactions = failedTransactions;
    }

    public long getTotalTimeMillis() {
        return totalTimeMillis;
    }

    public void setTotalTimeMillis(long totalTimeMillis) {
        this.totalTimeMillis = totalTimeMillis;
    }

    public double getTransactionsPerSecond() {
        return transactionsPerSecond;
    }

    public void setTransactionsPerSecond(double transactionsPerSecond) {
        this.transactionsPerSecond = transactionsPerSecond;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
