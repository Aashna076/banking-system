
package com.banking.transaction.service;

import com.banking.transaction.entity.Account;
import com.banking.transaction.repository.AccountRepository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final JdbcTemplate jdbcTemplate;

    public AccountService(
            AccountRepository accountRepository,
            JdbcTemplate jdbcTemplate) {

        this.accountRepository = accountRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    // Find account using account ID
    public Optional<Account> getAccountById(Long accountId) {
        return accountRepository.findById(accountId);
    }

    // Find account using account number
    public Optional<Account> getAccountByNumber(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber);
    }

    // Get all accounts
    public List<Account> getAllAccounts() {
        return accountRepository.findAll();
    }

    // Get all accounts belonging to a customer
    public List<Account> getAccountsByCustomer(Long customerId) {
        return accountRepository.findByCustomerCustomerId(customerId);
    }

    // Reset all account balances to their saved baseline values
    @Transactional
    public void resetBalancesToBaseline() {

        Integer missingBaselines = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM accounts a
                LEFT JOIN account_balance_baseline b
                    ON a.account_id = b.account_id
                WHERE b.account_id IS NULL
                """,
                Integer.class
        );

        Integer extraBaselines = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM account_balance_baseline b
                LEFT JOIN accounts a
                    ON b.account_id = a.account_id
                WHERE a.account_id IS NULL
                """,
                Integer.class
        );

        if (missingBaselines == null || extraBaselines == null
                || missingBaselines > 0 || extraBaselines > 0) {

            throw new IllegalStateException(
                    "Account baseline data does not match current accounts"
            );
        }

        jdbcTemplate.update(
                """
                UPDATE accounts a
                JOIN account_balance_baseline b
                    ON a.account_id = b.account_id
                SET a.balance = b.balance
                """
        );
    }
}
