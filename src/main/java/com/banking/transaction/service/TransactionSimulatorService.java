
package com.banking.transaction.service;

import com.banking.transaction.config.DatabaseRouteContext;
import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.entity.Account;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Service
public class TransactionSimulatorService {

    private static final long WORKLOAD_SEED = 20261130L;
    private static final int QUEUE_CAPACITY = 1000;

    private final AccountService accountService;
    private final TransactionExecutionService executionService;

    public TransactionSimulatorService(
            AccountService accountService,
            TransactionExecutionService executionService) {

        this.accountService = accountService;
        this.executionService = executionService;
    }

    public TransactionSimulationResult simulateTransactions(
            int totalTransactions,
            int workerThreads) {
        return simulateTransactions(totalTransactions, workerThreads, null);
    }

    public TransactionSimulationResult simulateTransactions(
            int totalTransactions,
            int workerThreads,
            ProgressListener progressListener) {

        try (DatabaseRouteContext.Scope ignored =
                     DatabaseRouteContext.useBenchmarkDatabase()) {
            return simulateTransactionsInBenchmarkDatabase(
                    totalTransactions,
                    workerThreads,
                    progressListener);
        }
    }

    private TransactionSimulationResult simulateTransactionsInBenchmarkDatabase(
            int totalTransactions,
            int workerThreads,
            ProgressListener progressListener) {

        if (totalTransactions <= 0) {
            throw new IllegalArgumentException(
                    "Total transactions must be greater than zero");
        }

        if (workerThreads < 1 || workerThreads > 20) {
            throw new IllegalArgumentException(
                    "Worker threads must be between 1 and 20");
        }

        List<Account> accounts = accountService.getAllAccounts();

        List<Long> accountIds = accounts.stream()
                .map(Account::getAccountId)
                .sorted(Comparator.naturalOrder())
                .toList();

        if (accountIds.size() < 2) {
            throw new IllegalStateException(
                    "At least two accounts are required");
        }

        String runId = UUID.randomUUID().toString();
        List<SimulationInstruction> workload =
                generateWorkload(totalTransactions, accountIds, runId);

        long successfulTransactions = 0;
        long failedTransactions = 0;

        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                workerThreads,
                workerThreads,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                new ThreadPoolExecutor.AbortPolicy()
        );

        ExecutorCompletionService<Boolean> completionService =
                new ExecutorCompletionService<>(executor);

        long startTime = System.nanoTime();

        try {
            for (int start = 0;
                 start < workload.size();
                 start += QUEUE_CAPACITY) {

                int end = Math.min(
                        start + QUEUE_CAPACITY,
                        workload.size()
                );

                int batchSize = end - start;

                for (int i = start; i < end; i++) {

                    SimulationInstruction instruction = workload.get(i);

                    completionService.submit(() -> {
                        try (DatabaseRouteContext.Scope ignored =
                                     DatabaseRouteContext
                                             .useBenchmarkDatabase()) {
                            executeInstruction(instruction, runId);
                            return true;
                        } catch (RuntimeException exception) {
                            return false;
                        }
                    });
                }

                for (int i = 0; i < batchSize; i++) {

                    Future<Boolean> completedTask =
                            completionService.take();

                    try {
                        if (completedTask.get()) {
                            successfulTransactions++;
                        } else {
                            failedTransactions++;
                        }
                    } catch (ExecutionException exception) {
                        failedTransactions++;
                    }
                }

                if (progressListener != null) {
                    progressListener.onBatchCompleted(
                            end,
                            totalTransactions,
                            successfulTransactions,
                            failedTransactions);
                }
            }

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Simulation was interrupted", exception);

        } finally {

            shutdownExecutorAndWait(executor);
        }

        long elapsedNanos = System.nanoTime() - startTime;
        long totalTimeMillis =
                TimeUnit.NANOSECONDS.toMillis(elapsedNanos);
        double transactionsPerSecond = elapsedNanos <= 0
                ? 0
                : totalTransactions
                        / (elapsedNanos / 1_000_000_000.0);

        return new TransactionSimulationResult(
                runId,
                WORKLOAD_SEED,
                totalTransactions,
                workerThreads,
                successfulTransactions,
                failedTransactions,
                totalTimeMillis,
                transactionsPerSecond
        );
    }

    private List<SimulationInstruction> generateWorkload(
            int totalTransactions,
            List<Long> accountIds,
            String runId) {

        Random random = new Random(WORKLOAD_SEED);

        List<SimulationInstruction> workload =
                new ArrayList<>(totalTransactions);

        for (int i = 0; i < totalTransactions; i++) {

            int sourceIndex = random.nextInt(accountIds.size());

            Long sourceAccountId = accountIds.get(sourceIndex);

            int operation = random.nextInt(3);

            BigDecimal amount = BigDecimal.valueOf(
                    random.nextInt(1, 101)
            ).setScale(2);

            Long destinationAccountId = null;

            if (operation == 2) {

                int destinationIndex =
                        random.nextInt(accountIds.size() - 1);

                if (destinationIndex >= sourceIndex) {
                    destinationIndex++;
                }

                destinationAccountId = accountIds.get(destinationIndex);
            }

            workload.add(new SimulationInstruction(
                    i,
                    "SIM-IDEM-" + runId + "-" + i,
                    operation,
                    sourceAccountId,
                    destinationAccountId,
                    amount
            ));
        }

        return workload;
    }

    private void executeInstruction(
            SimulationInstruction instruction,
            String runId) {

        String reference =
                "SIM-" + runId + "-" + instruction.number();

        switch (instruction.operation()) {

            case 0:
                executionService.executeSimulationDeposit(
                        reference,
                        instruction.idempotencyKey(),
                        instruction.sourceAccountId(),
                        instruction.amount()
                );
                break;

            case 1:
                executionService.executeSimulationWithdrawal(
                        reference,
                        instruction.idempotencyKey(),
                        instruction.sourceAccountId(),
                        instruction.amount()
                );
                break;

            case 2:
                executionService.executeSimulationTransfer(
                        reference,
                        instruction.idempotencyKey(),
                        instruction.sourceAccountId(),
                        instruction.destinationAccountId(),
                        instruction.amount()
                );
                break;

            default:
                throw new IllegalStateException(
                        "Unknown transaction operation");
        }
    }

    // Safely shut down executor and wait for all worker threads.
    private void shutdownExecutorAndWait(ThreadPoolExecutor executor) {

        executor.shutdown();

        boolean interrupted = false;

        try {
            if (!executor.awaitTermination(60, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }

            while (!executor.isTerminated()) {
                try {
                    executor.awaitTermination(1, TimeUnit.SECONDS);
                } catch (InterruptedException exception) {
                    interrupted = true;
                    executor.shutdownNow();
                }
            }

        } catch (InterruptedException exception) {

            interrupted = true;
            executor.shutdownNow();

            while (!executor.isTerminated()) {
                try {
                    executor.awaitTermination(1, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    interrupted = true;
                }
            }

        } finally {

            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @FunctionalInterface
    public interface ProgressListener {
        void onBatchCompleted(
                int completedTransactions,
                int totalTransactions,
                long successfulTransactions,
                long failedTransactions);
    }

    private record SimulationInstruction(
            int number,
            String idempotencyKey,
            int operation,
            Long sourceAccountId,
            Long destinationAccountId,
            BigDecimal amount) {
    }
}
