package com.banking.transaction;

import com.banking.transaction.config.TestDatabaseSafetyInitializer;
import com.banking.transaction.dto.CustomerTransactionResponse;
import com.banking.transaction.dto.TransactionRequest;
import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.CustomerStatus;
import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionAuditLog;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.CustomerRepository;
import com.banking.transaction.repository.TransactionAuditLogRepository;
import com.banking.transaction.repository.TransactionRepository;
import com.banking.transaction.service.CustomerTransactionService;
import com.banking.transaction.service.TransactionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

@SpringBootTest
@ContextConfiguration(initializers = TestDatabaseSafetyInitializer.class)
class TransactionRollbackIntegrationTest {

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private CustomerTransactionService customerTransactionService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private TransactionRepository transactionRepository;

    @MockitoSpyBean
    private TransactionAuditLogRepository auditLogRepository;

    private Long customerId;
    private Long accountId;
    private Long secondAccountId;
    private final List<Long> testCustomerIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        resetRepositorySpies();
        testCustomerIds.clear();

        Customer customer = new Customer();
        customer.setFirstName("Rollback");
        customer.setLastName("Tester");
        customer.setEmail(UUID.randomUUID() + "@test.com");
        customer.setPhone("9876543210");
        customer.setStatus(CustomerStatus.ACTIVE);
        customer = customerRepository.saveAndFlush(customer);
        customerId = customer.getCustomerId();
        testCustomerIds.add(customerId);

        Account first = new Account();
        first.setCustomer(customer);
        first.setAccountNumber(
                "R1" + UUID.randomUUID().toString().replace("-", "")
                        .substring(0, 10));
        first.setAccountType(AccountType.SAVINGS);
        first.setBalance(new BigDecimal("10000.00"));
        first.setStatus(AccountStatus.ACTIVE);
        accountId = accountRepository.saveAndFlush(first).getAccountId();

        Account second = new Account();
        second.setCustomer(customer);
        second.setAccountNumber(
                "R2" + UUID.randomUUID().toString().replace("-", "")
                        .substring(0, 10));
        second.setAccountType(AccountType.CURRENT);
        second.setBalance(new BigDecimal("5000.00"));
        second.setStatus(AccountStatus.ACTIVE);
        secondAccountId = accountRepository.saveAndFlush(second).getAccountId();
    }

    @AfterEach
    void cleanUp() {
        resetRepositorySpies();
        for (Long id : testCustomerIds) {
            jdbcTemplate.update(
                    """
                    DELETE FROM failed_transactions
                    WHERE transaction_id IN (
                        SELECT transaction_id FROM transactions
                        WHERE from_account_id IN (
                            SELECT account_id FROM accounts WHERE customer_id = ?
                        ) OR to_account_id IN (
                            SELECT account_id FROM accounts WHERE customer_id = ?
                        )
                    )
                    """,
                    id, id);
            jdbcTemplate.update(
                    """
                    DELETE FROM transaction_audit_logs
                    WHERE transaction_id IN (
                        SELECT transaction_id FROM transactions
                        WHERE from_account_id IN (
                            SELECT account_id FROM accounts WHERE customer_id = ?
                        ) OR to_account_id IN (
                            SELECT account_id FROM accounts WHERE customer_id = ?
                        )
                    )
                    """,
                    id, id);
            jdbcTemplate.update(
                    """
                    DELETE FROM transactions
                    WHERE from_account_id IN (
                        SELECT account_id FROM accounts WHERE customer_id = ?
                    ) OR to_account_id IN (
                        SELECT account_id FROM accounts WHERE customer_id = ?
                    )
                    """,
                    id, id);
            jdbcTemplate.update("DELETE FROM accounts WHERE customer_id = ?", id);
            jdbcTemplate.update("DELETE FROM customers WHERE customer_id = ?", id);
        }
    }

    @Test
    void rollsBackBalanceWhenTransactionPersistenceFails() {
        doThrow(new DataAccessResourceFailureException("Simulated TX save error"))
                .when(transactionRepository)
                .save(any(Transaction.class));

        assertThrows(DataAccessResourceFailureException.class,
                () -> transactionService.deposit(
                        "RB-TX-" + UUID.randomUUID(),
                        accountId,
                        new BigDecimal("1500.00")));

        assertEquals(new BigDecimal("10000.00"),
                accountRepository.findById(accountId).orElseThrow().getBalance());
        assertEquals(0, countTransactionsForAccount(accountId));
        assertEquals(0, countAuditsForAccount(accountId));
    }

    @Test
    void rollsBackBalanceAndTransactionWhenAuditLogPersistenceFails() {
        doThrow(new DataAccessResourceFailureException("Simulated audit error"))
                .when(auditLogRepository)
                .save(any(TransactionAuditLog.class));

        assertThrows(DataAccessResourceFailureException.class,
                () -> transactionService.withdraw(
                        "RB-AUD-" + UUID.randomUUID(),
                        accountId,
                        new BigDecimal("1500.00")));

        assertEquals(new BigDecimal("10000.00"),
                accountRepository.findById(accountId).orElseThrow().getBalance());
        assertEquals(0, countTransactionsForAccount(accountId));
        assertEquals(0, countAuditsForAccount(accountId));
    }

    @Test
    void rollsBackBothTransferAccountsWhenAuditLogFails() {
        doThrow(new DataAccessResourceFailureException("Simulated audit error"))
                .when(auditLogRepository)
                .save(any(TransactionAuditLog.class));

        assertThrows(DataAccessResourceFailureException.class,
                () -> transactionService.transfer(
                        "RB-TR-" + UUID.randomUUID(),
                        accountId,
                        secondAccountId,
                        new BigDecimal("2000.00")));

        assertEquals(new BigDecimal("10000.00"),
                accountRepository.findById(accountId).orElseThrow().getBalance());
        assertEquals(new BigDecimal("5000.00"),
                accountRepository.findById(secondAccountId).orElseThrow().getBalance());
        assertEquals(0, countTransactionsForAccount(accountId));
        assertEquals(0, countTransactionsForAccount(secondAccountId));
    }

    @Test
    void retrySucceedsWithSameIdempotencyKeyAfterUnexpectedFailure() {
        String key = "RETRY-AFTER-FAIL-" + UUID.randomUUID();
        doThrow(new DataAccessResourceFailureException("Transient audit outage"))
                .when(auditLogRepository)
                .save(any(TransactionAuditLog.class));

        assertThrows(DataAccessResourceFailureException.class,
                () -> customerTransactionService.deposit(
                        customerId,
                        new TransactionRequest(
                                accountId, key, new BigDecimal("500.00"))));

        // Balance must remain untouched while the failed attempt is logged separately.
        assertEquals(new BigDecimal("10000.00"),
                accountRepository.findById(accountId).orElseThrow().getBalance());

        // Clear the transient failure and retry with the same idempotency key.
        reset(auditLogRepository);
        CustomerTransactionResponse retried = customerTransactionService.deposit(
                customerId,
                new TransactionRequest(
                        accountId, key, new BigDecimal("500.00")));

        assertEquals("SUCCESS", retried.status());
        assertEquals(new BigDecimal("10500.00"),
                accountRepository.findById(accountId).orElseThrow().getBalance());
    }

    private int countTransactionsForAccount(Long targetAccountId) {
        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM transactions
                WHERE from_account_id = ? OR to_account_id = ?
                """,
                Integer.class,
                targetAccountId,
                targetAccountId);
        return count == null ? 0 : count;
    }

    private int countAuditsForAccount(Long targetAccountId) {
        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM transaction_audit_logs
                WHERE account_id = ?
                """,
                Integer.class,
                targetAccountId);
        return count == null ? 0 : count;
    }

    // Reset each Mockito spy separately so varargs avoids generic array creation on JpaRepository<?, Long>.
    private void resetRepositorySpies() {
        reset(transactionRepository);
        reset(auditLogRepository);
    }
}
