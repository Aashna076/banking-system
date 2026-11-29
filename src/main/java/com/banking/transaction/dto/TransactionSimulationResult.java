
package com.banking.transaction.dto;

public class TransactionSimulationResult {

    private String runId;
    private long workloadSeed;

    private int totalTransactions;
    private int workerThreads;

    private long successfulTransactions;
    private long failedTransactions;

    private long totalTimeMillis;
    private double transactionsPerSecond;

    public TransactionSimulationResult() {
    }

    public TransactionSimulationResult(
            String runId,
            long workloadSeed,
            int totalTransactions,
            int workerThreads,
            long successfulTransactions,
            long failedTransactions,
            long totalTimeMillis,
            double transactionsPerSecond) {

        this.runId = runId;
        this.workloadSeed = workloadSeed;
        this.totalTransactions = totalTransactions;
        this.workerThreads = workerThreads;
        this.successfulTransactions = successfulTransactions;
        this.failedTransactions = failedTransactions;
        this.totalTimeMillis = totalTimeMillis;
        this.transactionsPerSecond = transactionsPerSecond;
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
}
