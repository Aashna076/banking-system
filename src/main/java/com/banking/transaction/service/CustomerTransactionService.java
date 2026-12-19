package com.banking.transaction.service;

import com.banking.transaction.dto.CustomerTransactionResponse;
import com.banking.transaction.dto.TransactionRequest;
import com.banking.transaction.dto.TransferRequest;
import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.exception.AccountNotFoundException;
import com.banking.transaction.exception.AccountOwnershipException;
import com.banking.transaction.exception.DuplicateTransactionException;
import com.banking.transaction.exception.InvalidTransactionException;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.function.Function;

/**
 * Customer-facing transaction orchestrator enforcing account ownership checks,
 * application + DB-level idempotency replay, and paginated customer history queries.
 */
@Service
public class CustomerTransactionService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(CustomerTransactionService.class);
    private static final int MAX_REFERENCE_ATTEMPTS = 5;

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionExecutionService executionService;

    public CustomerTransactionService(
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            TransactionExecutionService executionService) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.executionService = executionService;
    }

    public CustomerTransactionResponse deposit(
            Long customerId,
            TransactionRequest request) {
        verifyOwnedAccount(customerId, request.accountId());
        String idempotencyKey = request.idempotencyKey().trim();
        return executeIdempotently(
                idempotencyKey,
                TransactionType.DEPOSIT,
                null,
                request.accountId(),
                request.amount(),
                reference -> executionService.executeDeposit(
                        reference,
                        idempotencyKey,
                        request.accountId(),
                        request.amount()));
    }

    public CustomerTransactionResponse withdraw(
            Long customerId,
            TransactionRequest request) {
        verifyOwnedAccount(customerId, request.accountId());
        String idempotencyKey = request.idempotencyKey().trim();
        return executeIdempotently(
                idempotencyKey,
                TransactionType.WITHDRAWAL,
                request.accountId(),
                null,
                request.amount(),
                reference -> executionService.executeWithdrawal(
                        reference,
                        idempotencyKey,
                        request.accountId(),
                        request.amount()));
    }

    public CustomerTransactionResponse transfer(
            Long customerId,
            TransferRequest request) {
        verifyOwnedAccount(customerId, request.fromAccountId());

        Account destination = accountRepository
                .findByAccountNumber(request.toAccountNumber().trim())
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "Destination account not found"));

        if (destination.getAccountId().equals(request.fromAccountId())) {
            throw new InvalidTransactionException(
                    "Source and destination accounts must be different");
        }

        String idempotencyKey = request.idempotencyKey().trim();
        return executeIdempotently(
                idempotencyKey,
                TransactionType.TRANSFER,
                request.fromAccountId(),
                destination.getAccountId(),
                request.amount(),
                reference -> executionService.executeTransfer(
                        reference,
                        idempotencyKey,
                        request.fromAccountId(),
                        destination.getAccountId(),
                        request.amount()));
    }

    public Page<CustomerTransactionResponse> getHistory(
            Long customerId,
            Pageable pageable,
            TransactionType transactionType,
            TransactionStatus status,
            String reference) {
        String normalizedReference = reference == null
                || reference.isBlank()
                ? null
                : reference.trim().toLowerCase();
        if (normalizedReference != null
                && normalizedReference.length() > 50) {
            throw new InvalidTransactionException(
                    "Transaction reference search must not exceed 50 characters");
        }
        return transactionRepository
                .findCustomerTransactions(
                        customerId,
                        transactionType,
                        status,
                        normalizedReference,
                        pageable)
                .map(CustomerTransactionResponse::from);
    }

    private void verifyOwnedAccount(Long customerId, Long accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "Account not found: " + accountId));

        if (!account.getCustomer().getCustomerId().equals(customerId)) {
            LOGGER.warn(
                    "operation=OWNERSHIP_CHECK customerId={} accountId={} result=FORBIDDEN",
                    customerId,
                    accountId);
            throw new AccountOwnershipException(
                    "Account does not belong to the authenticated customer");
        }
    }

    private CustomerTransactionResponse executeIdempotently(
            String idempotencyKey,
            TransactionType type,
            Long fromAccountId,
            Long toAccountId,
            BigDecimal amount,
            Function<String, Transaction> execution) {
        Transaction previous = transactionRepository
                .findByIdempotencyKey(idempotencyKey)
                .orElse(null);
        if (previous != null) {
            return replayOrReject(
                    previous, type, fromAccountId, toAccountId, amount);
        }

        for (int attempt = 0; attempt < MAX_REFERENCE_ATTEMPTS; attempt++) {
            String reference = generateUniqueTransactionReference();
            try {
                return CustomerTransactionResponse.from(execution.apply(reference));
            } catch (DataIntegrityViolationException exception) {
                Transaction concurrentRetry = transactionRepository
                        .findByIdempotencyKey(idempotencyKey)
                        .orElse(null);
                if (concurrentRetry != null) {
                    return replayOrReject(
                            concurrentRetry, type, fromAccountId,
                            toAccountId, amount);
                }
                if (!transactionRepository
                        .existsByTransactionReference(reference)) {
                    LOGGER.error(
                            "event=transaction_failed transactionReference={} "
                                    + "fromAccountId={} toAccountId={} "
                                    + "operation={} result=FAILED "
                                    + "errorCategory=DATA_INTEGRITY_VIOLATION "
                                    + "thread={}",
                            reference,
                            fromAccountId,
                            toAccountId,
                            type,
                            Thread.currentThread().getName(),
                            exception);
                    throw exception;
                }
            }
        }

        throw new IllegalStateException(
                "Could not generate a unique transaction reference after retries");
    }

    private CustomerTransactionResponse replayOrReject(
            Transaction transaction,
            TransactionType type,
            Long fromAccountId,
            Long toAccountId,
            BigDecimal amount) {
        if (transaction.getTransactionType() != type
                || transaction.getAmount().compareTo(amount) != 0
                || !sameAccount(transaction.getFromAccount(), fromAccountId)
                || !sameAccount(transaction.getToAccount(), toAccountId)) {
            throw new DuplicateTransactionException(
                    "Idempotency key was already used for a different transaction");
        }
        if (transaction.getStatus() == TransactionStatus.REJECTED) {
            String reason = transaction.getFailureReason() == null
                    ? "The transaction was previously rejected"
                    : transaction.getFailureReason();
            throw new InvalidTransactionException(reason);
        }
        if (transaction.getStatus() != TransactionStatus.SUCCESS) {
            throw new DuplicateTransactionException(
                    "Idempotency key was already used for a different transaction");
        }
        LOGGER.info(
                "event=idempotency_replay transactionReference={} operation={} result=SUCCESS",
                transaction.getTransactionReference(),
                type);
        return CustomerTransactionResponse.from(transaction);
    }

    private boolean sameAccount(Account account, Long expectedAccountId) {
        return account == null
                ? expectedAccountId == null
                : account.getAccountId().equals(expectedAccountId);
    }

    private String generateUniqueTransactionReference() {
        for (int attempt = 0; attempt < MAX_REFERENCE_ATTEMPTS; attempt++) {
            String reference = "TXN-" + UUID.randomUUID()
                    .toString().replace("-", "").toUpperCase();
            if (!transactionRepository.existsByTransactionReference(reference)) {
                return reference;
            }
        }
        throw new IllegalStateException(
                "Could not generate a unique transaction reference after retries");
    }
}
