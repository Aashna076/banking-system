
package com.banking.transaction.service;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AuditResult;
import com.banking.transaction.entity.FailedTransaction;
import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionAuditLog;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.FailedTransactionRepository;
import com.banking.transaction.repository.TransactionAuditLogRepository;
import com.banking.transaction.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * Persists failure and business-rejection records in independent {@code REQUIRES_NEW}
 * transactions so audit trails commit cleanly after the main monetary transaction rolls back.
 */
@Service
public class FailureLoggingService {

    private final FailedTransactionRepository failedTransactionRepository;
    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final TransactionAuditLogRepository auditLogRepository;

    public FailureLoggingService(
            FailedTransactionRepository failedTransactionRepository,
            TransactionRepository transactionRepository,
            AccountRepository accountRepository,
            TransactionAuditLogRepository auditLogRepository) {

        this.failedTransactionRepository = failedTransactionRepository;
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.auditLogRepository = auditLogRepository;
    }

    // Save failed transaction independently
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logFailure(
            String transactionReference,
            Long fromAccountId,
            Long toAccountId,
            TransactionType transactionType,
            BigDecimal amount,
            String errorCategory,
            String reason,
            long durationMs) {

        // Retrieve accounts if they exist
        Account fromAccount = findAccountOrNull(fromAccountId);
        Account toAccount = findAccountOrNull(toAccountId);
        String normalizedReason = normalizeReason(reason);

        Transaction savedTransaction = saveTransaction(
                transactionReference,
                null,
                fromAccount,
                toAccount,
                transactionType,
                amount,
                TransactionStatus.FAILED,
                normalizedReason);

        // Save failure details
        FailedTransaction failedTransaction = new FailedTransaction();

        failedTransaction.setTransaction(savedTransaction);
        failedTransaction.setErrorCategory(errorCategory);
        failedTransaction.setReason(normalizedReason);

        failedTransactionRepository.save(failedTransaction);
        saveAuditLogs(
                savedTransaction,
                fromAccount,
                toAccount,
                transactionType,
                AuditResult.FAILED,
                normalizedReason,
                durationMs);
    }

    /**
     * Records a {@code REJECTED} attempt on the canonical {@code transactions} ledger
     * and {@code transaction_audit_logs} without creating duplicate {@code failed_transactions} rows.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logRejected(
            String transactionReference,
            String idempotencyKey,
            Long fromAccountId,
            Long toAccountId,
            TransactionType transactionType,
            BigDecimal amount,
            String reason,
            long durationMs) {

        Account fromAccount = findAccountOrNull(fromAccountId);
        Account toAccount = findAccountOrNull(toAccountId);
        String normalizedReason = normalizeReason(reason);

        Transaction rejectedTransaction = saveTransaction(
                transactionReference,
                idempotencyKey,
                fromAccount,
                toAccount,
                transactionType,
                amount,
                TransactionStatus.REJECTED,
                normalizedReason);

        saveAuditLogs(
                rejectedTransaction,
                fromAccount,
                toAccount,
                transactionType,
                AuditResult.REJECTED,
                normalizedReason,
                durationMs);
    }

    private Transaction saveTransaction(
            String transactionReference,
            String idempotencyKey,
            Account fromAccount,
            Account toAccount,
            TransactionType transactionType,
            BigDecimal amount,
            TransactionStatus status,
            String reason) {
        Transaction transaction = new Transaction();
        transaction.setTransactionReference(transactionReference);
        transaction.setIdempotencyKey(idempotencyKey);
        transaction.setFromAccount(fromAccount);
        transaction.setToAccount(toAccount);
        transaction.setTransactionType(transactionType);
        transaction.setAmount(amount);
        transaction.setStatus(status);
        transaction.setFailureReason(reason);
        return transactionRepository.save(transaction);
    }

    private void saveAuditLogs(
            Transaction transaction,
            Account fromAccount,
            Account toAccount,
            TransactionType transactionType,
            AuditResult result,
            String reason,
            long durationMs) {
        if (fromAccount == null && toAccount == null) {
            saveAuditLog(
                    transaction, null, transactionType, result, reason,
                    durationMs);
            return;
        }

        if (fromAccount != null) {
            saveAuditLog(
                    transaction, fromAccount, transactionType, result, reason,
                    durationMs);
        }
        if (toAccount != null
                && (fromAccount == null
                    || !Objects.equals(
                            toAccount.getAccountId(),
                            fromAccount.getAccountId()))) {
            saveAuditLog(
                    transaction, toAccount, transactionType, result, reason,
                    durationMs);
        }
    }

    private void saveAuditLog(
            Transaction transaction,
            Account account,
            TransactionType transactionType,
            AuditResult result,
            String reason,
            long durationMs) {
        TransactionAuditLog auditLog = new TransactionAuditLog();
        auditLog.setTransaction(transaction);
        auditLog.setAccount(account);
        auditLog.setAction(transactionType.name());
        auditLog.setResult(result);
        auditLog.setReason(reason);
        auditLog.setThreadName(Thread.currentThread().getName());
        auditLog.setDurationMs(durationMs);
        auditLogRepository.save(auditLog);
    }

    private Account findAccountOrNull(Long accountId) {
        return accountId == null
                ? null
                : accountRepository.findById(accountId).orElse(null);
    }

    private String normalizeReason(String reason) {
        String value = reason == null || reason.isBlank()
                ? "Transaction processing failed"
                : reason;
        return value.length() > 255 ? value.substring(0, 255) : value;
    }
}
