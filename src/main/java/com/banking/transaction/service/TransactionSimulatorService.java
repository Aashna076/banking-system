
package com.banking.transaction.service;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.entity.Account;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class TransactionSimulatorService {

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

        // Fetch all available accounts from the database.
        List<Account> accounts = accountService.getAllAccounts();

        if (accounts.size() < 2) {
            throw new IllegalStateException(
                    "At least two accounts are required for simulation");
        }

        List<Long> accountIds = accounts.stream()
                .map(Account::getAccountId)
                .toList();

        AtomicLong successfulTransactions = new AtomicLong(0);
        AtomicLong failedTransactions = new AtomicLong(0);

        CountDownLatch completionLatch =
                new CountDownLatch(totalTransactions);

        // Bounded thread pool with a queue capacity of 1000.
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

            for (int i = 0; i < totalTransactions; i++) {

                final int transactionNumber = i;

                executor.execute(() -> {

                    try {
                        processRandomTransaction(
                                transactionNumber,
                                accountIds
                        );

                        successfulTransactions.incrementAndGet();

                    } catch (RuntimeException exception) {

                        failedTransactions.incrementAndGet();

                    } finally {
                        completionLatch.countDown();
                    }
                });
            }

            // Wait until all transactions finish.
            completionLatch.await();

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Transaction simulation was interrupted",
                    exception
            );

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

        long endTime = System.nanoTime();

        long totalTimeMillis =
                (endTime - startTime) / 1_000_000;

        double transactionsPerSecond =
                totalTimeMillis == 0
                        ? 0
                        : totalTransactions /
                          (totalTimeMillis / 1000.0);

        return new TransactionSimulationResult(
                totalTransactions,
                workerThreads,
                successfulTransactions.get(),
                failedTransactions.get(),
                totalTimeMillis,
                transactionsPerSecond
        );
    }

    private void processRandomTransaction(
            int transactionNumber,
            List<Long> accountIds) {

        ThreadLocalRandom random = ThreadLocalRandom.current();

        int firstIndex = random.nextInt(accountIds.size());

        Long accountId = accountIds.get(firstIndex);

        int operation = random.nextInt(3);

        BigDecimal amount = BigDecimal.valueOf(
                random.nextInt(1, 101)
        ).setScale(2);

        String reference =
                "SIM-" + UUID.randomUUID();

        switch (operation) {

            case 0:
                executionService.executeDeposit(
                        reference,
                        accountId,
                        amount
                );
                break;

            case 1:
                executionService.executeWithdrawal(
                        reference,
                        accountId,
                        amount
                );
                break;

            case 2:

                int secondIndex;

                do {
                    secondIndex = random.nextInt(accountIds.size());
                } while (secondIndex == firstIndex);

                Long destinationAccountId =
                        accountIds.get(secondIndex);

                executionService.executeTransfer(
                        reference,
                        accountId,
                        destinationAccountId,
                        amount
                );
                break;

            default:
                throw new IllegalStateException(
                        "Unknown transaction operation");
        }
    }
}
