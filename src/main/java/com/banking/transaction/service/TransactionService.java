
package com.banking.transaction.service;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.entity.TransactionAuditLog;
import com.banking.transaction.entity.AuditResult;

import com.banking.transaction.exception.AccountNotFoundException;
import com.banking.transaction.exception.DuplicateTransactionException;
import com.banking.transaction.exception.InsufficientBalanceException;
import com.banking.transaction.exception.InvalidTransactionException;

import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.TransactionRepository;
import com.banking.transaction.repository.TransactionAuditLogRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Executes atomic deposits, withdrawals, and transfers inside {@code @Transactional}
 * boundaries using {@code PESSIMISTIC_WRITE} row locks and ascending account-ID
 * lock ordering to guarantee balance safety and prevent deadlocks.
 */
@Service
public class TransactionService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(TransactionService.class);

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionAuditLogRepository auditLogRepository;

    public TransactionService(
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            TransactionAuditLogRepository auditLogRepository) {

        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.auditLogRepository = auditLogRepository;
    }

    // Deposit money into an account
    @Transactional
    public Transaction deposit(
            String transactionReference,
            Long accountId,
            BigDecimal amount) {
        return deposit(transactionReference, null, accountId, amount);
    }

    @Transactional
    public Transaction deposit(
            String transactionReference,
            String idempotencyKey,
            Long accountId,
            BigDecimal amount) {

        long startTime = System.nanoTime();

        validateTransaction(transactionReference, amount);
        checkDuplicateTransaction(transactionReference);

        // Acquire PESSIMISTIC_WRITE row lock before validating status/balance
        // so concurrent threads serialize on the latest committed row state.
        Account account = lockAccount(accountId);
        validateActiveAccount(account, "Account");
        account.setBalance(account.getBalance().add(amount));

        return recordSuccessfulTransaction(
                transactionReference,
                idempotencyKey,
                null,
                account,
                TransactionType.DEPOSIT,
                amount,
                startTime,
                account);
    }

    // Withdraw money from an account
    @Transactional
    public Transaction withdraw(
            String transactionReference,
            Long accountId,
            BigDecimal amount) {
        return withdraw(transactionReference, null, accountId, amount);
    }

    @Transactional
    public Transaction withdraw(
            String transactionReference,
            String idempotencyKey,
            Long accountId,
            BigDecimal amount) {

        long startTime = System.nanoTime();

        validateTransaction(transactionReference, amount);
        checkDuplicateTransaction(transactionReference);

        // Lock first so concurrent withdrawals (e.g. 7,000 + 5,000 on 10,000)
        // never both read a stale sufficient balance before debiting.
        Account account = lockAccount(accountId);
        validateActiveAccount(account, "Account");

        if (account.getBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException(
                    "Insufficient balance in account: " + accountId);
        }

        account.setBalance(account.getBalance().subtract(amount));

        return recordSuccessfulTransaction(
                transactionReference,
                idempotencyKey,
                account,
                null,
                TransactionType.WITHDRAWAL,
                amount,
                startTime,
                account);
    }

    // Transfer money between two accounts
    @Transactional
    public Transaction transfer(
            String transactionReference,
            Long fromAccountId,
            Long toAccountId,
            BigDecimal amount) {
        return transfer(
                transactionReference, null, fromAccountId, toAccountId, amount);
    }

    @Transactional
    public Transaction transfer(
            String transactionReference,
            String idempotencyKey,
            Long fromAccountId,
            Long toAccountId,
            BigDecimal amount) {

        long startTime = System.nanoTime();

        validateTransaction(transactionReference, amount);

        if (fromAccountId == null || toAccountId == null
                || fromAccountId.equals(toAccountId)) {
            throw new InvalidTransactionException(
                    "Source and destination accounts must be different");
        }

        checkDuplicateTransaction(transactionReference);

        // Lock accounts in ascending ID order to prevent deadlocks
        Long firstAccountId = Math.min(fromAccountId, toAccountId);
        Long secondAccountId = Math.max(fromAccountId, toAccountId);

        Account firstAccount = lockAccount(firstAccountId);
        Account secondAccount = lockAccount(secondAccountId);

        Account fromAccount = fromAccountId.equals(firstAccountId)
                ? firstAccount : secondAccount;

        Account toAccount = toAccountId.equals(firstAccountId)
                ? firstAccount : secondAccount;

        // Both endpoints must be ACTIVE (neither FROZEN nor INACTIVE) before funds move.
        validateActiveAccount(fromAccount, "Account");
        validateActiveAccount(toAccount, "Destination account");

        if (fromAccount.getBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException(
                    "Insufficient balance in source account: "
                            + fromAccountId);
        }

        fromAccount.setBalance(fromAccount.getBalance().subtract(amount));
        toAccount.setBalance(toAccount.getBalance().add(amount));

        return recordSuccessfulTransaction(
                transactionReference,
                idempotencyKey,
                fromAccount,
                toAccount,
                TransactionType.TRANSFER,
                amount,
                startTime,
                fromAccount,
                toAccount);
    }

    private Account lockAccount(Long accountId) {
        LOGGER.debug(
                "operation=ACCOUNT_LOCK accountId={} lockMode=PESSIMISTIC_WRITE",
                accountId);
        return accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new AccountNotFoundException(
                        "Account not found: " + accountId));
    }

    private Transaction recordSuccessfulTransaction(
            String transactionReference,
            String idempotencyKey,
            Account fromAccount,
            Account toAccount,
            TransactionType type,
            BigDecimal amount,
            long startTime,
            Account... auditedAccounts) {

        Transaction transaction = new Transaction();
        transaction.setTransactionReference(transactionReference);
        transaction.setIdempotencyKey(idempotencyKey);
        transaction.setFromAccount(fromAccount);
        transaction.setToAccount(toAccount);
        transaction.setTransactionType(type);
        transaction.setAmount(amount);
        transaction.setStatus(TransactionStatus.SUCCESS);

        Transaction savedTransaction = transactionRepository.save(transaction);
        long durationMs = elapsedMillis(startTime);

        for (Account auditedAccount : auditedAccounts) {
            saveAuditLog(
                    savedTransaction,
                    auditedAccount,
                    type.name(),
                    AuditResult.SUCCESS,
                    null,
                    durationMs);
        }

        return savedTransaction;
    }

    // Save transaction audit details
    private void saveAuditLog(
            Transaction transaction,
            Account account,
            String action,
            AuditResult result,
            String reason,
            long durationMs) {

        TransactionAuditLog auditLog = new TransactionAuditLog();

        auditLog.setTransaction(transaction);
        auditLog.setAccount(account);
        auditLog.setAction(action);
        auditLog.setResult(result);
        auditLog.setReason(reason);
        auditLog.setThreadName(Thread.currentThread().getName());
        auditLog.setDurationMs(durationMs);

        auditLogRepository.save(auditLog);
    }

    static long elapsedMillis(long startTime) {
        return (System.nanoTime() - startTime) / 1_000_000;
    }

    // Validate transaction reference and amount
    private void validateTransaction(
            String transactionReference,
            BigDecimal amount) {

        if (transactionReference == null
                || transactionReference.isBlank()
                || transactionReference.length() > 50) {

            throw new InvalidTransactionException(
                    "Transaction reference must contain 1 to 50 characters");
        }

        if (!isPersistableAmount(amount)) {
            throw new InvalidTransactionException(
                    "Transaction amount must be positive with at most "
                            + "13 integer digits and 2 decimal places");
        }
    }

    static boolean isPersistableAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        BigDecimal normalized = amount.stripTrailingZeros();
        return normalized.scale() <= 2
                && normalized.precision() - normalized.scale() <= 13;
    }

    // Check duplicate transaction reference
    private void checkDuplicateTransaction(String reference) {

        if (transactionRepository.existsByTransactionReference(reference)) {
            throw new DuplicateTransactionException(
                    "Duplicate transaction reference: " + reference);
        }
    }

    // Validate account status
    private void validateActiveAccount(Account account, String accountLabel) {

        if (account.getStatus() == AccountStatus.FROZEN) {
            throw new InvalidTransactionException(
                    accountLabel + " is frozen");
        }
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new InvalidTransactionException(
                    accountLabel + " is not active");
        }
    }
}

