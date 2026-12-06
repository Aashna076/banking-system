
package com.banking.transaction.service;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.entity.SimulationBenchmarkResult;
import com.banking.transaction.repository.SimulationBenchmarkResultRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SimulationBenchmarkService {

    private final SimulationBenchmarkResultRepository benchmarkRepository;

    public SimulationBenchmarkService(
            SimulationBenchmarkResultRepository benchmarkRepository) {
        this.benchmarkRepository = benchmarkRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public SimulationBenchmarkResult saveBenchmark(
            TransactionSimulationResult result) {

        if (result == null) {
            throw new IllegalArgumentException(
                    "Simulation result cannot be null");
        }

        if (result.getRunId() == null || result.getRunId().isBlank()) {
            throw new IllegalArgumentException(
                    "Simulation run ID cannot be empty");
        }

        if (result.getTotalTransactions() <= 0
                || result.getWorkerThreads() <= 0) {
            throw new IllegalArgumentException(
                    "Invalid benchmark configuration");
        }

        if (result.getSuccessfulTransactions()
                + result.getFailedTransactions()
                != result.getTotalTransactions()) {
            throw new IllegalArgumentException(
                    "Transaction counts do not match total transactions");
        }

        if (benchmarkRepository.findByRunId(result.getRunId()).isPresent()) {
            throw new IllegalArgumentException(
                    "Benchmark result already exists for this run ID");
        }

        SimulationBenchmarkResult benchmark =
                new SimulationBenchmarkResult();

        benchmark.setRunId(result.getRunId());
        benchmark.setWorkloadSeed(result.getWorkloadSeed());
        benchmark.setTotalTransactions(result.getTotalTransactions());
        benchmark.setWorkerThreads(result.getWorkerThreads());
        benchmark.setSuccessfulTransactions(
                result.getSuccessfulTransactions());
        benchmark.setFailedTransactions(
                result.getFailedTransactions());
        benchmark.setTotalTimeMillis(result.getTotalTimeMillis());
        benchmark.setTransactionsPerSecond(
                result.getTransactionsPerSecond());

        return benchmarkRepository.save(benchmark);
    }

    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            readOnly = true)
    public List<SimulationBenchmarkResult> getAllBenchmarks() {
        return benchmarkRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            readOnly = true)
    public List<SimulationBenchmarkResult> getBenchmarksByWorkerCount(
            int workerThreads) {

        if (workerThreads < 1 || workerThreads > 20) {
            throw new IllegalArgumentException(
                    "Worker threads must be between 1 and 20");
        }

        return benchmarkRepository
                .findByWorkerThreadsOrderByCreatedAtDesc(workerThreads);
    }
}
