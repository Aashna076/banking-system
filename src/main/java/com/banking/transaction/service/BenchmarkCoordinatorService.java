
package com.banking.transaction.service;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.entity.SimulationBenchmarkResult;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class BenchmarkCoordinatorService {

    private final AccountService accountService;
    private final TransactionSimulatorService simulatorService;
    private final SimulationBenchmarkService benchmarkService;
    private final BenchmarkExecutionGate executionGate;

    private final ReentrantLock benchmarkLock = new ReentrantLock();

    public BenchmarkCoordinatorService(
            AccountService accountService,
            TransactionSimulatorService simulatorService,
            SimulationBenchmarkService benchmarkService,
            BenchmarkExecutionGate executionGate) {

        this.accountService = accountService;
        this.simulatorService = simulatorService;
        this.benchmarkService = benchmarkService;
        this.executionGate = executionGate;
    }

    public TransactionSimulationResult runBenchmark(
            int totalTransactions,
            int workerThreads) {

        if (!benchmarkLock.tryLock()) {
            throw new IllegalStateException(
                    "Another benchmark is already running. Please try again later."
            );
        }

        boolean benchmarkModeStarted = false;

        try {
            // Block new normal transactions and wait for ongoing ones.
            executionGate.beginBenchmark();
            benchmarkModeStarted = true;

            // Restore identical starting balances.
            accountService.resetBalancesToBaseline();

            // Execute internal simulation transactions.
            TransactionSimulationResult result =
                    simulatorService.simulateTransactions(
                            totalTransactions,
                            workerThreads
                    );

            // Persist benchmark result.
            benchmarkService.saveBenchmark(result);

            return result;

        } finally {

            try {
                if (benchmarkModeStarted) {
                    executionGate.endBenchmark();
                }
            } finally {
                benchmarkLock.unlock();
            }
        }
    }

    public List<SimulationBenchmarkResult> getAllBenchmarks() {
        return benchmarkService.getAllBenchmarks();
    }

    public List<SimulationBenchmarkResult> getBenchmarksByWorkerCount(
            int workerThreads) {

        return benchmarkService.getBenchmarksByWorkerCount(workerThreads);
    }
}
