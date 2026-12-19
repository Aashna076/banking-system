
package com.banking.transaction.service;

import com.banking.transaction.config.DatabaseRouteContext;
import com.banking.transaction.config.DatabaseRoutingDataSource;
import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.entity.SimulationBenchmarkResult;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Coordinates serialized benchmark execution exclusively against the isolated
 * {@code banking_system_benchmark} catalog while pausing concurrent normal transactions.
 */
@Service
public class BenchmarkCoordinatorService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(BenchmarkCoordinatorService.class);

    private final AccountService accountService;
    private final TransactionSimulatorService simulatorService;
    private final SimulationBenchmarkService benchmarkService;
    private final BenchmarkExecutionGate executionGate;
    private final DatabaseRoutingDataSource databaseRoutingDataSource;

    private final ReentrantLock benchmarkLock = new ReentrantLock();

    public BenchmarkCoordinatorService(
            AccountService accountService,
            TransactionSimulatorService simulatorService,
            SimulationBenchmarkService benchmarkService,
            BenchmarkExecutionGate executionGate,
            DatabaseRoutingDataSource databaseRoutingDataSource) {

        this.accountService = accountService;
        this.simulatorService = simulatorService;
        this.benchmarkService = benchmarkService;
        this.executionGate = executionGate;
        this.databaseRoutingDataSource = databaseRoutingDataSource;
    }

    public TransactionSimulationResult runBenchmark(
            int totalTransactions,
            int workerThreads) {
        return runBenchmarkInternal(totalTransactions, workerThreads, null);
    }

    public TransactionSimulationResult runBenchmark(
            int totalTransactions,
            int workerThreads,
            TransactionSimulatorService.ProgressListener progressListener) {
        return runBenchmarkInternal(
                totalTransactions, workerThreads, progressListener);
    }

    private TransactionSimulationResult runBenchmarkInternal(
            int totalTransactions,
            int workerThreads,
            TransactionSimulatorService.ProgressListener progressListener) {

        if (!benchmarkLock.tryLock()) {
            throw new IllegalStateException(
                    "Another benchmark is already running. Please try again later."
            );
        }

        boolean benchmarkModeStarted = false;

        try {
            databaseRoutingDataSource.verifyBenchmarkDatabaseAvailable();

            try (DatabaseRouteContext.Scope ignored =
                         DatabaseRouteContext.useBenchmarkDatabase()) {
                // Block new normal transactions and wait for ongoing ones.
                executionGate.beginBenchmark();
                benchmarkModeStarted = true;

                // Restore identical starting balances.
                accountService.resetBalancesToBaseline();

                // Execute internal simulation transactions.
                LOGGER.info(
                        "operation=BENCHMARK_START totalTransactions={} workerThreads={}",
                        totalTransactions,
                        workerThreads);
                TransactionSimulationResult result = progressListener == null
                        ? simulatorService.simulateTransactions(
                                totalTransactions,
                                workerThreads
                        )
                        : simulatorService.simulateTransactions(
                                totalTransactions,
                                workerThreads,
                                progressListener
                        );

                // Persist benchmark result.
                benchmarkService.saveBenchmark(result);
                LOGGER.info(
                        "operation=BENCHMARK_COMPLETE runId={} total={} success={} "
                                + "failed={} durationMs={} tps={}",
                        result.getRunId(),
                        result.getTotalTransactions(),
                        result.getSuccessfulTransactions(),
                        result.getFailedTransactions(),
                        result.getTotalTimeMillis(),
                        String.format(java.util.Locale.ROOT, "%.2f",
                                result.getTransactionsPerSecond()));

                return result;
            }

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
        return withBenchmarkDatabase(benchmarkService::getAllBenchmarks);
    }

    public List<SimulationBenchmarkResult> getBenchmarksByWorkerCount(
            int workerThreads) {

        return withBenchmarkDatabase(
                () -> benchmarkService.getBenchmarksByWorkerCount(
                        workerThreads));
    }

    private <T> T withBenchmarkDatabase(
            java.util.function.Supplier<T> operation) {
        databaseRoutingDataSource.verifyBenchmarkDatabaseAvailable();
        try (DatabaseRouteContext.Scope ignored =
                     DatabaseRouteContext.useBenchmarkDatabase()) {
            return operation.get();
        }
    }
}
