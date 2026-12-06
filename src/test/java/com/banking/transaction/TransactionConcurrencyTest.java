
package com.banking.transaction;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.CustomerStatus;
import com.banking.transaction.dto.CustomerTransactionResponse;
import com.banking.transaction.dto.TransactionRequest;
import com.banking.transaction.dto.TransferRequest;
import com.banking.transaction.config.TestDatabaseSafetyInitializer;
import com.banking.transaction.repository.TransactionRepository;
import com.banking.transaction.repository.AccountApplicationRepository;
import com.banking.transaction.service.AccountApplicationService;
import com.banking.transaction.service.CustomerTransactionService;

import com.banking.transaction.exception.DuplicateTransactionException;
import com.banking.transaction.exception.InsufficientBalanceException;

import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.CustomerRepository;
import com.banking.transaction.repository.TransactionAuditLogRepository;

import com.banking.transaction.service.TransactionExecutionService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ContextConfiguration(initializers = TestDatabaseSafetyInitializer.class)
class TransactionConcurrencyTest {

    @Autowired
    private TransactionExecutionService executionService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CustomerTransactionService customerTransactionService;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransactionAuditLogRepository auditLogRepository;

    @Autowired
    private AccountApplicationRepository applicationRepository;

    @Autowired
    private AccountApplicationService applicationService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long customerId;
    private Long accountId;
    private List<Long> testCustomerIds;

    @BeforeEach
    void setUp() {
        testCustomerIds = new ArrayList<>();

        // Create a unique customer for every test run.
        Customer customer = new Customer();

        customer.setFirstName("Concurrency");
        customer.setLastName("Test");
        customer.setEmail(UUID.randomUUID() + "@test.com");
        customer.setPhone("9999999999");
        customer.setStatus(CustomerStatus.ACTIVE);

        customer = customerRepository.saveAndFlush(customer);
        customerId = customer.getCustomerId();
        testCustomerIds.add(customerId);

        // Create a fresh account with Rs. 10,000 balance.
        Account account = new Account();

        account.setCustomer(customer);
       account.setAccountNumber("C" + UUID.randomUUID().toString().replace("-", "").substring(0, 10));
        account.setAccountType(AccountType.SAVINGS);
        account.setBalance(new BigDecimal("10000.00"));
        account.setStatus(AccountStatus.ACTIVE);

        account = accountRepository.saveAndFlush(account);

        accountId = account.getAccountId();
    }

    @AfterEach
    void cleanUpTestData() {
        if (testCustomerIds == null) {
            return;
        }

        for (Long testCustomerId : testCustomerIds) {
            jdbcTemplate.update(
                    """
                    DELETE FROM failed_transactions
                    WHERE transaction_id IN (
                        SELECT transaction_id FROM transactions
                        WHERE from_account_id IN (
                            SELECT account_id FROM accounts
                            WHERE customer_id = ?
                        ) OR to_account_id IN (
                            SELECT account_id FROM accounts
                            WHERE customer_id = ?
                        )
                    )
                    """,
                    testCustomerId,
                    testCustomerId);
            jdbcTemplate.update(
                    """
                    DELETE FROM transaction_audit_logs
                    WHERE transaction_id IN (
                        SELECT transaction_id FROM transactions
                        WHERE from_account_id IN (
                            SELECT account_id FROM accounts
                            WHERE customer_id = ?
                        ) OR to_account_id IN (
                            SELECT account_id FROM accounts
                            WHERE customer_id = ?
                        )
                    )
                    """,
                    testCustomerId,
                    testCustomerId);
            jdbcTemplate.update(
                    """
                    DELETE FROM transactions
                    WHERE from_account_id IN (
                        SELECT account_id FROM accounts
                        WHERE customer_id = ?
                    ) OR to_account_id IN (
                        SELECT account_id FROM accounts
                        WHERE customer_id = ?
                    )
                    """,
                    testCustomerId,
                    testCustomerId);
            jdbcTemplate.update(
                    "DELETE FROM accounts WHERE customer_id = ?",
                    testCustomerId);
            jdbcTemplate.update(
                    "DELETE FROM account_applications WHERE customer_id = ?",
                    testCustomerId);
            jdbcTemplate.update(
                    "DELETE FROM customers WHERE customer_id = ?",
                    testCustomerId);
        }
    }

    @Test
    void customerTransactionsGenerateDifferentReferencesForEachType() {
        CustomerTransactionResponse deposit =
                customerTransactionService.deposit(
                        customerId,
                        new TransactionRequest(
                                accountId, "KEY-DEPOSIT-" + UUID.randomUUID(),
                                new BigDecimal("100.00")));
        CustomerTransactionResponse withdrawal =
                customerTransactionService.withdraw(
                        customerId,
                        new TransactionRequest(
                                accountId, "KEY-WITHDRAW-" + UUID.randomUUID(),
                                new BigDecimal("50.00")));

        Account destination = new Account();
        destination.setCustomer(customerRepository.findById(customerId).orElseThrow());
        destination.setAccountNumber("D" + UUID.randomUUID()
                .toString().replace("-", "").substring(0, 10));
        destination.setAccountType(AccountType.SAVINGS);
        destination.setBalance(BigDecimal.ZERO);
        destination.setStatus(AccountStatus.ACTIVE);
        destination = accountRepository.saveAndFlush(destination);

        CustomerTransactionResponse transfer =
                customerTransactionService.transfer(
                        customerId,
                        new TransferRequest(
                                accountId,
                                destination.getAccountNumber(),
                                "KEY-TRANSFER-" + UUID.randomUUID(),
                                new BigDecimal("25.00")));

        assertNotEquals(deposit.transactionReference(),
                withdrawal.transactionReference());
        assertNotEquals(deposit.transactionReference(),
                transfer.transactionReference());
        assertNotEquals(withdrawal.transactionReference(),
                transfer.transactionReference());
        assertTrue(deposit.transactionReference().startsWith("TXN-"));
        assertTrue(withdrawal.transactionReference().startsWith("TXN-"));
        assertTrue(transfer.transactionReference().startsWith("TXN-"));
    }

    @Test
    void sameCustomerCanTransferBetweenCurrentAndSavingsInBothDirections() {
        Customer owner = customerRepository.findById(customerId).orElseThrow();
        Account savings = accountRepository.findById(accountId).orElseThrow();
        Account current = createAccount(
                owner, AccountType.CURRENT, new BigDecimal("10000.00"));
        current = accountRepository.saveAndFlush(current);

        CustomerTransactionResponse currentToSavings =
                customerTransactionService.transfer(
                        customerId,
                        new TransferRequest(
                                current.getAccountId(),
                                savings.getAccountNumber(),
                                "KEY-CURRENT-TO-SAVINGS-" + UUID.randomUUID(),
                                new BigDecimal("1000.00")));
        CustomerTransactionResponse savingsToCurrent =
                customerTransactionService.transfer(
                        customerId,
                        new TransferRequest(
                                savings.getAccountId(),
                                current.getAccountNumber(),
                                "KEY-SAVINGS-TO-CURRENT-" + UUID.randomUUID(),
                                new BigDecimal("500.00")));

        assertEquals("TRANSFER", currentToSavings.transactionType());
        assertEquals(current.getAccountNumber(),
                currentToSavings.fromAccountNumber());
        assertEquals(savings.getAccountNumber(),
                currentToSavings.toAccountNumber());
        assertEquals("TRANSFER", savingsToCurrent.transactionType());
        assertEquals(savings.getAccountNumber(),
                savingsToCurrent.fromAccountNumber());
        assertEquals(current.getAccountNumber(),
                savingsToCurrent.toAccountNumber());
        assertNotEquals(currentToSavings.transactionReference(),
                savingsToCurrent.transactionReference());
        assertEquals(new BigDecimal("9500.00"),
                accountRepository.findById(current.getAccountId())
                        .orElseThrow().getBalance());
        assertEquals(new BigDecimal("10500.00"),
                accountRepository.findById(savings.getAccountId())
                        .orElseThrow().getBalance());
    }

    @Test
    void customerCanTransferToAnAccountOwnedByAnotherCustomer() {
        Customer destinationCustomer = new Customer();
        destinationCustomer.setFirstName("Destination");
        destinationCustomer.setLastName("Customer");
        destinationCustomer.setEmail(UUID.randomUUID() + "@test.com");
        destinationCustomer.setPhone("9999999998");
        destinationCustomer.setStatus(CustomerStatus.ACTIVE);
        destinationCustomer = customerRepository.saveAndFlush(
                destinationCustomer);
        testCustomerIds.add(destinationCustomer.getCustomerId());
        Account destination = createAccount(
                destinationCustomer, AccountType.SAVINGS, BigDecimal.ZERO);
        destination = accountRepository.saveAndFlush(destination);

        CustomerTransactionResponse response =
                customerTransactionService.transfer(
                        customerId,
                        new TransferRequest(
                                accountId,
                                destination.getAccountNumber(),
                                "KEY-CROSS-CUSTOMER-" + UUID.randomUUID(),
                                new BigDecimal("250.00")));

        assertEquals("TRANSFER", response.transactionType());
        assertEquals(destination.getAccountNumber(),
                response.toAccountNumber());
        assertEquals(new BigDecimal("9750.00"),
                accountRepository.findById(accountId)
                        .orElseThrow().getBalance());
        assertEquals(new BigDecimal("250.00"),
                accountRepository.findById(destination.getAccountId())
                        .orElseThrow().getBalance());
    }

    @Test
    void concurrentTransfersInOppositeDirectionsCompleteWithoutDeadlock()
            throws Exception {
        Customer owner = customerRepository.findById(customerId).orElseThrow();
        Account secondAccount = createAccount(
                owner, AccountType.CURRENT, new BigDecimal("10000.00"));
        secondAccount = accountRepository.saveAndFlush(secondAccount);
        Long secondAccountId = secondAccount.getAccountId();
        String secondAccountNumber = secondAccount.getAccountNumber();
        String firstAccountNumber = accountRepository.findById(accountId)
                .orElseThrow().getAccountNumber();
        String firstKey = "KEY-CONCURRENT-FORWARD-" + UUID.randomUUID();
        String secondKey = "KEY-CONCURRENT-REVERSE-" + UUID.randomUUID();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Future<CustomerTransactionResponse> forward = executor.submit(() -> {
                ready.countDown();
                start.await();
                return customerTransactionService.transfer(
                        customerId,
                        new TransferRequest(
                                accountId, secondAccountNumber, firstKey,
                                new BigDecimal("1000.00")));
            });
            Future<CustomerTransactionResponse> reverse = executor.submit(() -> {
                ready.countDown();
                start.await();
                return customerTransactionService.transfer(
                        customerId,
                        new TransferRequest(
                                secondAccountId, firstAccountNumber, secondKey,
                                new BigDecimal("1000.00")));
            });

            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            CustomerTransactionResponse forwardResult =
                    forward.get(30, TimeUnit.SECONDS);
            CustomerTransactionResponse reverseResult =
                    reverse.get(30, TimeUnit.SECONDS);

            assertNotEquals(forwardResult.transactionReference(),
                    reverseResult.transactionReference());
            assertEquals(new BigDecimal("10000.00"),
                    accountRepository.findById(accountId)
                            .orElseThrow().getBalance());
            assertEquals(new BigDecimal("10000.00"),
                    accountRepository.findById(secondAccountId)
                            .orElseThrow().getBalance());
            assertEquals(2, transactionRepository.findAll().stream()
                    .filter(transaction ->
                            firstKey.equals(transaction.getIdempotencyKey())
                                    || secondKey.equals(
                                            transaction.getIdempotencyKey()))
                    .count());
        } finally {
            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void concurrentRetryWithSameIdempotencyKeyReturnsOneTransaction()
            throws Exception {
        String key = "CONCURRENT-" + UUID.randomUUID();
        TransactionRequest request = new TransactionRequest(
                accountId, key, new BigDecimal("100.00"));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Future<CustomerTransactionResponse> first = executor.submit(() -> {
                ready.countDown();
                start.await();
                return customerTransactionService.deposit(customerId, request);
            });
            Future<CustomerTransactionResponse> second = executor.submit(() -> {
                ready.countDown();
                start.await();
                return customerTransactionService.deposit(customerId, request);
            });

            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            CustomerTransactionResponse firstResult =
                    first.get(30, TimeUnit.SECONDS);
            CustomerTransactionResponse secondResult =
                    second.get(30, TimeUnit.SECONDS);

            assertEquals(firstResult.transactionId(), secondResult.transactionId());
            assertEquals(firstResult.transactionReference(),
                    secondResult.transactionReference());
            assertEquals(1, transactionRepository.findAll().stream()
                    .filter(transaction -> key.equals(
                            transaction.getIdempotencyKey()))
                    .count());
            Account updated = accountRepository.findById(accountId).orElseThrow();
            assertEquals(new BigDecimal("10100.00"), updated.getBalance());
        } finally {
            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void approvedApplicationsGetUniqueAccountsAndCannotBeReapproved() {
        AccountApplication first = newApplication();
        AccountApplication second = newApplication();

        AccountApplication approvedFirst =
                applicationService.approveApplication(first.getApplicationId());
        AccountApplication approvedSecond =
                applicationService.approveApplication(second.getApplicationId());

        assertEquals(AccountApplicationStatus.APPROVED,
                approvedFirst.getStatus());
        assertEquals(AccountApplicationStatus.APPROVED,
                approvedSecond.getStatus());
        assertNotNull(approvedFirst.getAccount().getAccountNumber());
        assertNotNull(approvedSecond.getAccount().getAccountNumber());
        assertNotEquals(approvedFirst.getAccount().getAccountNumber(),
                approvedSecond.getAccount().getAccountNumber());

        long accountsBeforeRetry =
                accountRepository.findByCustomerCustomerId(customerId).size();
        assertThrows(IllegalStateException.class,
                () -> applicationService.approveApplication(
                        first.getApplicationId()));
        assertEquals(accountsBeforeRetry,
                accountRepository.findByCustomerCustomerId(customerId).size());
    }

    @Test
    void rejectedApplicationDoesNotCreateAnAccount() {
        AccountApplication application = newApplication();
        long accountCountBefore =
                accountRepository.findByCustomerCustomerId(customerId).size();

        AccountApplication rejected = applicationService.rejectApplication(
                application.getApplicationId(), "Documents are incomplete");

        assertEquals(AccountApplicationStatus.REJECTED, rejected.getStatus());
        assertEquals(accountCountBefore,
                accountRepository.findByCustomerCustomerId(customerId).size());
    }

    private AccountApplication newApplication() {
        AccountApplication application = new AccountApplication();
        application.setCustomer(customerRepository.findById(customerId).orElseThrow());
        application.setAccountType(AccountType.SAVINGS);
        application.setStatus(AccountApplicationStatus.PENDING);
        application.setApplicationReference("APP-" + UUID.randomUUID());
        return applicationRepository.saveAndFlush(application);
    }

    private Account createAccount(
            Customer customer,
            AccountType accountType,
            BigDecimal balance) {
        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(
                "C" + UUID.randomUUID().toString()
                        .replace("-", "").substring(0, 10));
        account.setAccountType(accountType);
        account.setBalance(balance);
        account.setStatus(AccountStatus.ACTIVE);
        return account;
    }

    @Test
    void concurrentWithdrawalsShouldNotCauseNegativeBalance()
            throws Exception {

        // Generate unique references for every execution.
        String testId = UUID.randomUUID().toString();

        String reference7000 = "CONC-7000-" + testId;
        String reference5000 = "CONC-5000-" + testId;

        // Create two worker threads.
        ExecutorService executor = Executors.newFixedThreadPool(2);

        // Synchronize both threads before starting withdrawals.
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {

            Future<Boolean> withdrawal7000 = executor.submit(() -> {

                ready.countDown();
                start.await();

                try {
                    executionService.executeWithdrawal(
                            reference7000,
                            accountId,
                            new BigDecimal("7000.00")
                    );

                    return true;

                } catch (InsufficientBalanceException exception) {

                    return false;
                }
            });

            Future<Boolean> withdrawal5000 = executor.submit(() -> {

                ready.countDown();
                start.await();

                try {
                    executionService.executeWithdrawal(
                            reference5000,
                            accountId,
                            new BigDecimal("5000.00")
                    );

                    return true;

                } catch (InsufficientBalanceException exception) {

                    return false;
                }
            });

            // Wait until both threads are ready.
            assertTrue(
                    ready.await(10, TimeUnit.SECONDS),
                    "Both threads should be ready"
            );

            // Start both withdrawals together.
            start.countDown();

            boolean firstSucceeded =
                    withdrawal7000.get(30, TimeUnit.SECONDS);

            boolean secondSucceeded =
                    withdrawal5000.get(30, TimeUnit.SECONDS);

            // Exactly one withdrawal must succeed.
            assertNotEquals(
                    firstSucceeded,
                    secondSucceeded,
                    "Exactly one withdrawal should succeed"
            );

            // Read the final account balance from MySQL.
            Account updatedAccount =
                    accountRepository.findById(accountId).orElseThrow();

            BigDecimal finalBalance = updatedAccount.getBalance();

            // Balance must never become negative.
            assertTrue(
                    finalBalance.compareTo(BigDecimal.ZERO) >= 0,
                    "Account balance must never become negative"
            );

            // Final balance must be either Rs. 3,000 or Rs. 5,000.
            assertTrue(
                    finalBalance.equals(new BigDecimal("3000.00"))
                    || finalBalance.equals(new BigDecimal("5000.00")),
                    "Final balance should be 3000 or 5000, but was: "
                            + finalBalance
            );

        } finally {

            // Release waiting threads if an assertion fails.
            start.countDown();

            executor.shutdownNow();

            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void sequentialIdempotentRetryExecutesDepositOnceAndReplaysResult() {
        String key = "SEQ-DEP-" + UUID.randomUUID();
        TransactionRequest request = new TransactionRequest(
                accountId, key, new BigDecimal("500.00"));

        CustomerTransactionResponse first =
                customerTransactionService.deposit(customerId, request);
        CustomerTransactionResponse second =
                customerTransactionService.deposit(customerId, request);

        assertEquals(first.transactionId(), second.transactionId());
        assertEquals(first.transactionReference(),
                second.transactionReference());
        assertEquals(new BigDecimal("10500.00"),
                accountRepository.findById(accountId)
                        .orElseThrow().getBalance());

        long txCount = transactionRepository.findAll().stream()
                .filter(t -> key.equals(t.getIdempotencyKey()))
                .count();
        assertEquals(1, txCount);

        long auditCount = auditLogRepository.findAll().stream()
                .filter(a -> a.getTransaction().getTransactionId()
                        .equals(first.transactionId()))
                .count();
        assertEquals(1, auditCount);
    }

    @Test
    void concurrentDepositRaceWithSameIdempotencyKeyCreditsBalanceOnce()
            throws Exception {
        int threads = 4;
        String key = "KEY-123-" + UUID.randomUUID();
        TransactionRequest request = new TransactionRequest(
                accountId, key, new BigDecimal("500.00"));
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);

        try {
            List<Future<CustomerTransactionResponse>> futures =
                    new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return customerTransactionService.deposit(
                            customerId, request);
                }));
            }

            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            List<CustomerTransactionResponse> responses = new ArrayList<>();
            for (Future<CustomerTransactionResponse> future : futures) {
                responses.add(future.get(30, TimeUnit.SECONDS));
            }

            Long expectedTxId = responses.get(0).transactionId();
            String expectedRef = responses.get(0).transactionReference();
            for (CustomerTransactionResponse response : responses) {
                assertEquals(expectedTxId, response.transactionId());
                assertEquals(expectedRef, response.transactionReference());
            }

            assertEquals(new BigDecimal("10500.00"),
                    accountRepository.findById(accountId)
                            .orElseThrow().getBalance());

            long txCount = transactionRepository.findAll().stream()
                    .filter(t -> key.equals(t.getIdempotencyKey()))
                    .count();
            assertEquals(1, txCount);

            long auditCount = auditLogRepository.findAll().stream()
                    .filter(a -> a.getTransaction().getTransactionId()
                            .equals(expectedTxId))
                    .count();
            assertEquals(1, auditCount);
        } finally {
            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void reusingIdempotencyKeyWithDifferentAmountTypeOrAccountIsRejected() {
        Customer owner = customerRepository.findById(customerId).orElseThrow();
        Account secondAccount = createAccount(
                owner, AccountType.CURRENT, new BigDecimal("2000.00"));
        secondAccount = accountRepository.saveAndFlush(secondAccount);
        Long secondAccountId = secondAccount.getAccountId();

        String key = "REUSE-CONFLICT-" + UUID.randomUUID();
        customerTransactionService.deposit(
                customerId,
                new TransactionRequest(
                        accountId, key, new BigDecimal("500.00")));

        assertThrows(DuplicateTransactionException.class,
                () -> customerTransactionService.deposit(
                        customerId,
                        new TransactionRequest(
                                accountId, key, new BigDecimal("600.00"))));

        assertThrows(DuplicateTransactionException.class,
                () -> customerTransactionService.withdraw(
                        customerId,
                        new TransactionRequest(
                                accountId, key, new BigDecimal("500.00"))));

        assertThrows(DuplicateTransactionException.class,
                () -> customerTransactionService.deposit(
                        customerId,
                        new TransactionRequest(
                                secondAccountId, key, new BigDecimal("500.00"))));

        assertEquals(new BigDecimal("10500.00"),
                accountRepository.findById(accountId)
                        .orElseThrow().getBalance());
        assertEquals(new BigDecimal("2000.00"),
                accountRepository.findById(secondAccountId)
                        .orElseThrow().getBalance());
    }

    @Test
    void concurrentDepositsOnSameAccountPreserveExactTotalBalance()
            throws Exception {
        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);

        try {
            List<Future<CustomerTransactionResponse>> futures =
                    new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final int index = i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return customerTransactionService.deposit(
                            customerId,
                            new TransactionRequest(
                                    accountId,
                                    "CONC-DEP-" + index + "-"
                                            + UUID.randomUUID(),
                                    new BigDecimal("250.00")));
                }));
            }

            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            for (Future<CustomerTransactionResponse> future : futures) {
                assertNotNull(future.get(30, TimeUnit.SECONDS)
                        .transactionId());
            }

            assertEquals(new BigDecimal("12000.00"),
                    accountRepository.findById(accountId)
                            .orElseThrow().getBalance());
        } finally {
            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void concurrentTransfersBetweenAccountsConserveTotalBalance()
            throws Exception {
        Customer owner = customerRepository.findById(customerId).orElseThrow();
        Account secondAccount = createAccount(
                owner, AccountType.CURRENT, new BigDecimal("10000.00"));
        secondAccount = accountRepository.saveAndFlush(secondAccount);
        Long secondAccountId = secondAccount.getAccountId();
        String secondAccountNumber = secondAccount.getAccountNumber();

        int transferCount = 6;
        ExecutorService executor = Executors.newFixedThreadPool(transferCount);
        CountDownLatch ready = new CountDownLatch(transferCount);
        CountDownLatch start = new CountDownLatch(1);

        try {
            List<Future<CustomerTransactionResponse>> futures =
                    new ArrayList<>();
            for (int i = 0; i < transferCount; i++) {
                final int index = i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return customerTransactionService.transfer(
                            customerId,
                            new TransferRequest(
                                    accountId,
                                    secondAccountNumber,
                                    "CONC-TR-" + index + "-"
                                            + UUID.randomUUID(),
                                    new BigDecimal("300.00")));
                }));
            }

            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            for (Future<CustomerTransactionResponse> future : futures) {
                Long txId = future.get(30, TimeUnit.SECONDS).transactionId();
                long auditsForTx = auditLogRepository.findAll().stream()
                        .filter(a -> a.getTransaction().getTransactionId()
                                .equals(txId))
                        .count();
                assertEquals(2, auditsForTx);
            }

            BigDecimal firstFinal = accountRepository.findById(accountId)
                    .orElseThrow().getBalance();
            BigDecimal secondFinal = accountRepository.findById(secondAccountId)
                    .orElseThrow().getBalance();
            assertEquals(new BigDecimal("8200.00"), firstFinal);
            assertEquals(new BigDecimal("11800.00"), secondFinal);
            assertEquals(new BigDecimal("20000.00"),
                    firstFinal.add(secondFinal));
        } finally {
            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }
}
