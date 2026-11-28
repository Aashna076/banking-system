
package com.banking.transaction.dto;

public class TransactionSimulationResult {

    private int totalTransactions;
    private int workerThreads;
    private long successfulTransactions;
    private long failedTransactions;
    private long totalTimeMillis;
    private double transactionsPerSecond;

    public TransactionSimulationResult() {
    }

    public TransactionSimulationResult(
            int totalTransactions,
            int workerThreads,
            long successfulTransactions,
            long failedTransactions,
            long totalTimeMillis,
            double transactionsPerSecond) {

        this.totalTransactions = totalTransactions;
        this.workerThreads = workerThreads;
        this.successfulTransactions = successfulTransactions;
        this.failedTransactions = failedTransactions;
        this.totalTimeMillis = totalTimeMillis;
        this.transactionsPerSecond = transactionsPerSecond;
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
