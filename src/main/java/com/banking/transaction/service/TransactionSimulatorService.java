
package com.banking.transaction.service;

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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class TransactionSimulatorService {

    private static final long WORKLOAD_SEED = 20261130L;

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

        // Generate the complete workload before execution.
        List<SimulationInstruction> workload =
                generateWorkload(totalTransactions, accountIds);

        String runId = UUID.randomUUID().toString();

        AtomicLong successfulTransactions = new AtomicLong();
        AtomicLong failedTransactions = new AtomicLong();

        CountDownLatch completionLatch =
                new CountDownLatch(totalTransactions);

        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                workerThreads,
                workerThreads,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(1000),
                new ThreadPoolExecutor.CallerRunsPolicy()
        );

        long startTime = System.nanoTime();

        try {
            for (SimulationInstruction instruction : workload) {

                executor.execute(() -> {
                    try {
                        executeInstruction(instruction, runId);
                        successfulTransactions.incrementAndGet();

                    } catch (RuntimeException exception) {
                        failedTransactions.incrementAndGet();

                    } finally {
                        completionLatch.countDown();
                    }
                });
            }

            completionLatch.await();

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Simulation was interrupted", exception);

        } finally {

            executor.shutdown();

            try {
                if (!executor.awaitTermination(60, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                }
            } catch (InterruptedException exception) {
                executor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }

        long totalTimeMillis =
                TimeUnit.NANOSECONDS.toMillis(
                        System.nanoTime() - startTime);

        double transactionsPerSecond = totalTimeMillis == 0
                ? 0
                : totalTransactions / (totalTimeMillis / 1000.0);

        return new TransactionSimulationResult(
                totalTransactions,
                workerThreads,
                successfulTransactions.get(),
                failedTransactions.get(),
                totalTimeMillis,
                transactionsPerSecond
        );
    }

    private List<SimulationInstruction> generateWorkload(
            int totalTransactions,
            List<Long> accountIds) {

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

                int destinationIndex = random.nextInt(accountIds.size() - 1);

                if (destinationIndex >= sourceIndex) {
                    destinationIndex++;
                }

                destinationAccountId = accountIds.get(destinationIndex);
            }

            workload.add(new SimulationInstruction(
                    i,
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
                executionService.executeDeposit(
                        reference,
                        instruction.sourceAccountId(),
                        instruction.amount()
                );
                break;

            case 1:
                executionService.executeWithdrawal(
                        reference,
                        instruction.sourceAccountId(),
                        instruction.amount()
                );
                break;

            case 2:
                executionService.executeTransfer(
                        reference,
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

    private record SimulationInstruction(
            int number,
            int operation,
            Long sourceAccountId,
            Long destinationAccountId,
            BigDecimal amount) {
    }
}
