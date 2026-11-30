
package com.banking.transaction.service;

import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionType;

import com.banking.transaction.exception.AccountNotFoundException;
import com.banking.transaction.exception.DuplicateTransactionException;
import com.banking.transaction.exception.InsufficientBalanceException;
import com.banking.transaction.exception.InvalidTransactionException;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
public class TransactionExecutionService {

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

    // Normal deposit
    public Transaction executeDeposit(
            String reference, Long accountId, BigDecimal amount) {

        return executionGate.executeNormalTransaction(
                () -> executeDepositInternal(reference, accountId, amount)
        );
    }

    // Normal withdrawal
    public Transaction executeWithdrawal(
            String reference, Long accountId, BigDecimal amount) {

        return executionGate.executeNormalTransaction(
                () -> executeWithdrawalInternal(reference, accountId, amount)
        );
    }

    // Normal transfer
    public Transaction executeTransfer(
            String reference, Long fromAccountId,
            Long toAccountId, BigDecimal amount) {

        return executionGate.executeNormalTransaction(
                () -> executeTransferInternal(
                        reference, fromAccountId, toAccountId, amount)
        );
    }

    // Internal simulator deposit
    public Transaction executeSimulationDeposit(
            String reference, Long accountId, BigDecimal amount) {

        return executeDepositInternal(reference, accountId, amount);
    }

    // Internal simulator withdrawal
    public Transaction executeSimulationWithdrawal(
            String reference, Long accountId, BigDecimal amount) {

        return executeWithdrawalInternal(reference, accountId, amount);
    }

    // Internal simulator transfer
    public Transaction executeSimulationTransfer(
            String reference, Long fromAccountId,
            Long toAccountId, BigDecimal amount) {

        return executeTransferInternal(
                reference, fromAccountId, toAccountId, amount);
    }

    private Transaction executeDepositInternal(
            String reference, Long accountId, BigDecimal amount) {

        try {
            return transactionService.deposit(reference, accountId, amount);
        } catch (DuplicateTransactionException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            logFailureSafely(reference, null, accountId,
                    TransactionType.DEPOSIT, amount, exception);
            throw exception;
        }
    }

    private Transaction executeWithdrawalInternal(
            String reference, Long accountId, BigDecimal amount) {

        try {
            return transactionService.withdraw(reference, accountId, amount);
        } catch (DuplicateTransactionException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            logFailureSafely(reference, accountId, null,
                    TransactionType.WITHDRAWAL, amount, exception);
            throw exception;
        }
    }

    private Transaction executeTransferInternal(
            String reference, Long fromAccountId,
            Long toAccountId, BigDecimal amount) {

        try {
            return transactionService.transfer(
                    reference, fromAccountId, toAccountId, amount);
        } catch (DuplicateTransactionException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            logFailureSafely(reference, fromAccountId, toAccountId,
                    TransactionType.TRANSFER, amount, exception);
            throw exception;
        }
    }

    private void logFailureSafely(
            String reference,
            Long fromAccountId,
            Long toAccountId,
            TransactionType type,
            BigDecimal amount,
            RuntimeException exception) {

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
                    reason
            );
        } catch (RuntimeException loggingException) {
            // Preserve the original transaction exception.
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
