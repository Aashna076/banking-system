
package com.banking.transaction.service;

import com.banking.transaction.dto.AdminAccountResponse;
import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.exception.AccountNotFoundException;
import com.banking.transaction.repository.AccountRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Manages administrative bank-account lifecycle transitions (freezing/unfreezing)
 * and isolated benchmark baseline balance resets.
 */
@Service
public class AccountService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(AccountService.class);

    private final AccountRepository accountRepository;
    private final JdbcTemplate jdbcTemplate;

    public AccountService(
            AccountRepository accountRepository,
            JdbcTemplate jdbcTemplate) {

        this.accountRepository = accountRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            readOnly = true)
    public List<Account> getAllAccounts() {
        return accountRepository.findAll();
    }

    /**
     * Freezes an active customer bank account without disabling the customer's
     * login user; frozen accounts reject deposits, withdrawals, and transfers.
     */
    @Transactional
    public AdminAccountResponse freezeAccount(Long accountId) {
        return updateAccountStatus(
                accountId,
                AccountStatus.ACTIVE,
                AccountStatus.FROZEN,
                "FREEZE",
                "Account is already frozen",
                "Only active accounts can be frozen");
    }

    /**
     * Restores a frozen bank account back to ACTIVE status under a row lock.
     */
    @Transactional
    public AdminAccountResponse unfreezeAccount(Long accountId) {
        return updateAccountStatus(
                accountId,
                AccountStatus.FROZEN,
                AccountStatus.ACTIVE,
                "UNFREEZE",
                "Account is already active",
                "Only frozen accounts can be unfrozen");
    }

    private AdminAccountResponse updateAccountStatus(
            Long accountId,
            AccountStatus requiredStatus,
            AccountStatus targetStatus,
            String operationName,
            String alreadyInTargetMessage,
            String invalidStateMessage) {
        if (accountId == null || accountId <= 0) {
            throw new IllegalArgumentException("Account ID must be positive");
        }

        // Acquire PESSIMISTIC_WRITE lock so concurrent transactions or status
        // updates cannot interleave between status check and commit.
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> {
                    LOGGER.warn(
                            "operation={} accountId={} result=REJECTED reason=account_not_found",
                            operationName,
                            accountId);
                    return new AccountNotFoundException(
                            "Account not found: " + accountId);
                });

        if (account.getStatus() == targetStatus) {
            LOGGER.warn(
                    "operation={} accountId={} currentStatus={} result=REJECTED reason=already_in_target",
                    operationName,
                    accountId,
                    account.getStatus());
            throw new IllegalStateException(alreadyInTargetMessage);
        }
        if (account.getStatus() != requiredStatus) {
            LOGGER.warn(
                    "operation={} accountId={} currentStatus={} result=REJECTED reason=invalid_state",
                    operationName,
                    accountId,
                    account.getStatus());
            throw new IllegalStateException(invalidStateMessage);
        }

        account.setStatus(targetStatus);
        Account savedAccount = accountRepository.save(account);
        LOGGER.info(
                "operation={} accountId={} newStatus={} result=SUCCESS",
                operationName,
                accountId,
                savedAccount.getStatus());
        return AdminAccountResponse.from(savedAccount);
    }

    // Reset benchmark accounts strictly from their persisted baseline table so
    // sequential 50,000-transaction runs start from identical deterministic state.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void resetBalancesToBaseline() {

        Integer missingBaselines = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM accounts a
                LEFT JOIN benchmark_account_balance_baseline b
                    ON a.account_id = b.account_id
                WHERE b.account_id IS NULL
                """,
                Integer.class
        );

        Integer extraBaselines = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM benchmark_account_balance_baseline b
                LEFT JOIN accounts a
                    ON b.account_id = a.account_id
                WHERE a.account_id IS NULL
                """,
                Integer.class
        );

        if (missingBaselines == null || extraBaselines == null
                || missingBaselines > 0 || extraBaselines > 0) {
            LOGGER.error(
                    "operation=BENCHMARK_BASELINE_RESET result=FAILED "
                            + "missingBaselines={} extraBaselines={}",
                    missingBaselines,
                    extraBaselines);
            throw new IllegalStateException(
                    "Benchmark baseline data does not match current accounts"
            );
        }

        int updatedRows = jdbcTemplate.update(
                """
                UPDATE accounts a
                JOIN benchmark_account_balance_baseline b
                    ON a.account_id = b.account_id
                SET a.balance = b.balance
                """
        );
        LOGGER.info(
                "operation=BENCHMARK_BASELINE_RESET accountsReset={} result=SUCCESS",
                updatedRows);
    }
}
