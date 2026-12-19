package com.banking.transaction.service;

import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.exception.AccountNotFoundException;
import com.banking.transaction.exception.DuplicateTransactionException;
import com.banking.transaction.exception.InsufficientBalanceException;
import com.banking.transaction.exception.InvalidTransactionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.function.Supplier;

/**
 * Coordinates transaction execution with {@link BenchmarkExecutionGate}, emits
 * structured key-value lifecycle logs, and persists {@code REJECTED}/{@code FAILED}
 * audit/failure records out-of-band after financial rollbacks.
 */
@Service
public class TransactionExecutionService {

    private static final String TRANSACTION_LOG_MESSAGE =
            "event={} timestamp={} transactionReference={} accountId={} "
                    + "fromAccountId={} toAccountId={} operation={} "
                    + "result={} durationMs={} errorCategory={} thread={}";

    private static final Logger LOGGER =
            LoggerFactory.getLogger(TransactionExecutionService.class);

    private final TransactionService transactionService;
    private final FailureLoggingService failureLoggingService;
    private final BenchmarkExecutionGate executionGate;

    public TransactionExecutionService(
            TransactionService transactionService,
            FailureLoggingService failureLoggingService,
            BenchmarkExecutionGate executionGate) {

        this.transactionService = transactionService;
        this.failureLoggingService = failureLoggingService;
        this.executionGate = executionGate;
    }

    public Transaction executeDeposit(
            String reference, Long accountId, BigDecimal amount) {
        return executeDeposit(reference, null, accountId, amount);
    }

    public Transaction executeDeposit(
            String reference,
            String idempotencyKey,
            Long accountId,
            BigDecimal amount) {
        return executionGate.executeNormalTransaction(
                () -> executeInternal(
                        reference, idempotencyKey, null, accountId,
                        TransactionType.DEPOSIT, amount, false,
                        () -> transactionService.deposit(
                                reference, idempotencyKey, accountId, amount)));
    }

    public Transaction executeWithdrawal(
            String reference, Long accountId, BigDecimal amount) {
        return executeWithdrawal(reference, null, accountId, amount);
    }

    public Transaction executeWithdrawal(
            String reference,
            String idempotencyKey,
            Long accountId,
            BigDecimal amount) {
        return executionGate.executeNormalTransaction(
                () -> executeInternal(
                        reference, idempotencyKey, accountId, null,
                        TransactionType.WITHDRAWAL, amount, false,
                        () -> transactionService.withdraw(
                                reference, idempotencyKey, accountId, amount)));
    }

    public Transaction executeTransfer(
            String reference, Long fromAccountId,
            Long toAccountId, BigDecimal amount) {
        return executeTransfer(
                reference, null, fromAccountId, toAccountId, amount);
    }

    public Transaction executeTransfer(
            String reference,
            String idempotencyKey,
            Long fromAccountId,
            Long toAccountId,
            BigDecimal amount) {
        return executionGate.executeNormalTransaction(
                () -> executeInternal(
                        reference, idempotencyKey, fromAccountId, toAccountId,
                        TransactionType.TRANSFER, amount, false,
                        () -> transactionService.transfer(
                                reference, idempotencyKey,
                                fromAccountId, toAccountId, amount)));
    }

    public Transaction executeSimulationDeposit(
            String reference,
            String idempotencyKey,
            Long accountId,
            BigDecimal amount) {
        return executeInternal(
                reference, idempotencyKey, null, accountId,
                TransactionType.DEPOSIT, amount, true,
                () -> transactionService.deposit(
                        reference, idempotencyKey, accountId, amount));
    }

    public Transaction executeSimulationWithdrawal(
            String reference,
            String idempotencyKey,
            Long accountId,
            BigDecimal amount) {
        return executeInternal(
                reference, idempotencyKey, accountId, null,
                TransactionType.WITHDRAWAL, amount, true,
                () -> transactionService.withdraw(
                        reference, idempotencyKey, accountId, amount));
    }

    public Transaction executeSimulationTransfer(
            String reference,
            String idempotencyKey,
            Long fromAccountId,
            Long toAccountId,
            BigDecimal amount) {
        return executeInternal(
                reference, idempotencyKey, fromAccountId, toAccountId,
                TransactionType.TRANSFER, amount, true,
                () -> transactionService.transfer(
                        reference, idempotencyKey,
                        fromAccountId, toAccountId, amount));
    }

    private Transaction executeInternal(
            String reference,
            String idempotencyKey,
            Long fromAccountId,
            Long toAccountId,
            TransactionType type,
            BigDecimal amount,
            boolean benchmarkOperation,
            Supplier<Transaction> operation) {

        long startTime = System.nanoTime();
        if (!benchmarkOperation) {
            LOGGER.debug(
                    "event=transaction_initiated timestamp={} transactionReference={} "
                            + "accountId={} fromAccountId={} toAccountId={} operation={}",
                    Instant.now(),
                    reference,
                    fromAccountId == null ? toAccountId : fromAccountId,
                    fromAccountId,
                    toAccountId,
                    type);
        }
        try {
            Transaction transaction = operation.get();
            logTransactionOutcome(
                    "transaction_processed",
                    reference,
                    fromAccountId,
                    toAccountId,
                    type,
                    "SUCCESS",
                    "NONE",
                    TransactionService.elapsedMillis(startTime),
                    benchmarkOperation,
                    false);
            return transaction;
        } catch (DuplicateTransactionException exception) {
            logTransactionOutcome(
                    "transaction_rejected", reference, fromAccountId,
                    toAccountId, type, "REJECTED",
                    "DUPLICATE_TRANSACTION",
                    TransactionService.elapsedMillis(startTime),
                    benchmarkOperation, false);
            throw exception;
        } catch (DataIntegrityViolationException exception) {
            // Concurrent duplicate idempotency_key inserts on customer APIs are
            // recoverable because CustomerTransactionService re-reads the winner row.
            boolean retryableIdempotentConflict =
                    !benchmarkOperation
                            && idempotencyKey != null
                            && !idempotencyKey.isBlank();
            logTransactionOutcome(
                    retryableIdempotentConflict
                            ? "transaction_conflict"
                            : "transaction_failed",
                    reference, fromAccountId, toAccountId, type,
                    retryableIdempotentConflict ? "CONFLICT" : "FAILED",
                    retryableIdempotentConflict
                            ? "CONCURRENCY_CONFLICT"
                            : "DATA_INTEGRITY_VIOLATION",
                    TransactionService.elapsedMillis(startTime),
                    benchmarkOperation,
                    !retryableIdempotentConflict);
            throw exception;
        } catch (InsufficientBalanceException
                 | AccountNotFoundException
                 | InvalidTransactionException exception) {
            long durationMs = TransactionService.elapsedMillis(startTime);
            // Customer business rejections record status=REJECTED without adding
            // a failed_transactions row; benchmark runs classify them as FAILED.
            if (benchmarkOperation) {
                logFailureSafely(
                        reference, fromAccountId, toAccountId,
                        type, amount, exception, durationMs);
            } else {
                logRejectionSafely(
                        reference, idempotencyKey, fromAccountId, toAccountId,
                        type, amount, exception, durationMs);
            }
            logTransactionOutcome(
                    benchmarkOperation
                            ? "transaction_failed" : "transaction_rejected",
                    reference, fromAccountId, toAccountId, type,
                    benchmarkOperation ? "FAILED" : "REJECTED",
                    getErrorCategory(exception), durationMs,
                    benchmarkOperation, false);
            throw exception;
        } catch (RuntimeException exception) {
            long durationMs = TransactionService.elapsedMillis(startTime);
            logFailureSafely(reference, fromAccountId, toAccountId,
                    type, amount, exception, durationMs);
            logTransactionOutcome(
                    "transaction_failed", reference, fromAccountId,
                    toAccountId, type, "FAILED",
                    getErrorCategory(exception), durationMs,
                    benchmarkOperation, true);
            throw exception;
        }
    }

    private void logFailureSafely(
            String reference,
            Long fromAccountId,
            Long toAccountId,
            TransactionType type,
            BigDecimal amount,
            RuntimeException exception,
            long durationMs) {

        if (reference == null || reference.isBlank()
                || amount == null
                || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        String category = getErrorCategory(exception);
        String reason = exception.getMessage() == null
                ? "Transaction failed"
                : exception.getMessage();

        try {
            failureLoggingService.logFailure(
                    reference,
                    fromAccountId,
                    toAccountId,
                    type,
                    amount,
                    category,
                    reason,
                    durationMs);
        } catch (RuntimeException loggingException) {
            if (loggingException != exception) {
                exception.addSuppressed(loggingException);
            }
        }
    }

    private void logRejectionSafely(
            String reference,
            String idempotencyKey,
            Long fromAccountId,
            Long toAccountId,
            TransactionType type,
            BigDecimal amount,
            RuntimeException exception,
            long durationMs) {

        if (idempotencyKey == null
                || idempotencyKey.isBlank()
                || idempotencyKey.length() > 100
                || !TransactionService.isPersistableAmount(amount)
                || reference == null
                || reference.isBlank()
                || reference.length() > 50) {
            return;
        }

        String reason = exception.getMessage() == null
                ? "Transaction rejected"
                : exception.getMessage();

        try {
            failureLoggingService.logRejected(
                    reference,
                    idempotencyKey,
                    fromAccountId,
                    toAccountId,
                    type,
                    amount,
                    reason,
                    durationMs);
        } catch (RuntimeException loggingException) {
            if (loggingException != exception) {
                exception.addSuppressed(loggingException);
            }
        }
    }

    private void logTransactionOutcome(
            String event,
            String reference,
            Long fromAccountId,
            Long toAccountId,
            TransactionType type,
            String result,
            String errorCategory,
            long durationMs,
            boolean benchmarkOperation,
            boolean unexpectedFailure) {

        if (benchmarkOperation
                && !unexpectedFailure
                && !LOGGER.isDebugEnabled()) {
            return;
        }

        Object[] arguments = {
                event,
                Instant.now(),
                reference,
                fromAccountId == null ? toAccountId : fromAccountId,
                fromAccountId,
                toAccountId,
                type,
                result,
                durationMs,
                errorCategory,
                Thread.currentThread().getName()
        };

        if (unexpectedFailure) {
            LOGGER.error(TRANSACTION_LOG_MESSAGE, arguments);
        } else if (benchmarkOperation) {
            LOGGER.debug(TRANSACTION_LOG_MESSAGE, arguments);
        } else if ("SUCCESS".equals(result)) {
            LOGGER.info(TRANSACTION_LOG_MESSAGE, arguments);
        } else {
            LOGGER.warn(TRANSACTION_LOG_MESSAGE, arguments);
        }
    }

    private String getErrorCategory(RuntimeException exception) {
        if (exception instanceof InsufficientBalanceException) {
            return "INSUFFICIENT_BALANCE";
        }
        if (exception instanceof AccountNotFoundException) {
            return "ACCOUNT_NOT_FOUND";
        }
        if (exception instanceof InvalidTransactionException) {
            return "INVALID_TRANSACTION";
        }
        return "PROCESSING_ERROR";
    }
}
