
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

    public Optional<Account> getAccountById(Long accountId) {
        return accountRepository.findById(accountId);
    }

    public Optional<Account> getAccountByNumber(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber);
    }

    public List<Account> getAllAccounts() {
        return accountRepository.findAll();
    }

    public List<Account> getAccountsByCustomer(Long customerId) {
        return accountRepository.findByCustomerCustomerId(customerId);
    }

    // Reset account balances using the dedicated benchmark baseline.
    @Transactional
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

            throw new IllegalStateException(
                    "Benchmark baseline data does not match current accounts"
            );
        }

        jdbcTemplate.update(
                """
                UPDATE accounts a
                JOIN benchmark_account_balance_baseline b
                    ON a.account_id = b.account_id
                SET a.balance = b.balance
                """
        );
    }
}
