
package com.banking.transaction;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.CustomerStatus;
import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
        int iterations = 10;

        for (int iteration = 1; iteration <= iterations; iteration++) {
            Customer iterationCustomer = new Customer();
            iterationCustomer.setFirstName("ConcurrencyIter" + iteration);
            iterationCustomer.setLastName("Test");
            iterationCustomer.setEmail(UUID.randomUUID() + "@test.com");
            iterationCustomer.setPhone("9999999999");
            iterationCustomer.setStatus(CustomerStatus.ACTIVE);
            iterationCustomer = customerRepository.saveAndFlush(iterationCustomer);
            Long iterationCustomerId = iterationCustomer.getCustomerId();
            testCustomerIds.add(iterationCustomerId);

            Account iterationAccount = createAccount(
                    iterationCustomer, AccountType.SAVINGS,
                    new BigDecimal("10000.00"));
            iterationAccount = accountRepository.saveAndFlush(iterationAccount);
            Long iterationAccountId = iterationAccount.getAccountId();

            String suffix = iteration + "-" + UUID.randomUUID()
                    .toString().replace("-", "").substring(0, 12);
            String reference7000 = "CONC-7000-" + suffix;
            String reference5000 = "CONC-5000-" + suffix;
            String key7000 = "CONC-KEY-7000-" + suffix;
            String key5000 = "CONC-KEY-5000-" + suffix;

            ExecutorService executor = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);

            try {
                Future<Boolean> withdrawal7000 = executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        executionService.executeWithdrawal(
                                reference7000,
                                key7000,
                                iterationAccountId,
                                new BigDecimal("7000.00"));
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
                                key5000,
                                iterationAccountId,
                                new BigDecimal("5000.00"));
                        return true;
                    } catch (InsufficientBalanceException exception) {
                        return false;
                    }
                });

                assertTrue(
                        ready.await(10, TimeUnit.SECONDS),
                        "Both threads should be ready on iteration " + iteration);

                start.countDown();

                boolean firstSucceeded = withdrawal7000.get(30, TimeUnit.SECONDS);
                boolean secondSucceeded = withdrawal5000.get(30, TimeUnit.SECONDS);

                // Exactly one withdrawal must succeed per iteration.
                assertNotEquals(
                        firstSucceeded,
                        secondSucceeded,
                        "Exactly one withdrawal should succeed on iteration "
                                + iteration);

                Account updatedAccount = accountRepository.findById(iterationAccountId)
                        .orElseThrow();
                BigDecimal finalBalance = updatedAccount.getBalance();

                assertTrue(
                        finalBalance.compareTo(BigDecimal.ZERO) >= 0,
                        "Account balance must never become negative on iteration "
                                + iteration);

                BigDecimal expectedBalance = firstSucceeded
                        ? new BigDecimal("3000.00")
                        : new BigDecimal("5000.00");
                assertTrue(
                        finalBalance.equals(new BigDecimal("3000.00"))
                                || finalBalance.equals(new BigDecimal("5000.00")),
                        "Final balance should be 3000.00 or 5000.00 on iteration "
                                + iteration + ", but was: " + finalBalance);
                assertEquals(expectedBalance, finalBalance);

                Page<Transaction> history = transactionRepository.findByCustomerId(
                        iterationCustomerId,
                        PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt")));
                assertEquals(2, history.getTotalElements(),
                        "Expected 1 SUCCESS and 1 REJECTED transaction on iteration "
                                + iteration);

                List<Transaction> transactions = history.getContent();
                List<Transaction> successes = transactions.stream()
                        .filter(tx -> tx.getStatus() == TransactionStatus.SUCCESS)
                        .toList();
                List<Transaction> rejections = transactions.stream()
                        .filter(tx -> tx.getStatus() == TransactionStatus.REJECTED)
                        .toList();
                assertEquals(1, successes.size());
                assertEquals(1, rejections.size());

                Transaction successTx = successes.get(0);
                Transaction rejectedTx = rejections.get(0);
                String expectedWinnerRef = firstSucceeded ? reference7000 : reference5000;
                String expectedLoserRef = firstSucceeded ? reference5000 : reference7000;
                BigDecimal expectedWinnerAmount = firstSucceeded
                        ? new BigDecimal("7000.00") : new BigDecimal("5000.00");
                BigDecimal expectedLoserAmount = firstSucceeded
                        ? new BigDecimal("5000.00") : new BigDecimal("7000.00");
                String expectedRejectionReason =
                        "Insufficient balance in account: " + iterationAccountId;

                assertEquals(expectedWinnerRef, successTx.getTransactionReference());
                assertEquals(expectedWinnerAmount, successTx.getAmount());
                assertNull(successTx.getFailureReason());

                assertEquals(expectedLoserRef, rejectedTx.getTransactionReference());
                assertEquals(expectedLoserAmount, rejectedTx.getAmount());
                assertEquals(expectedRejectionReason, rejectedTx.getFailureReason());

                List<Map<String, Object>> successAudits = jdbcTemplate.queryForList(
                        """
                        SELECT account_id, action, result, reason
                        FROM transaction_audit_logs
                        WHERE transaction_id = ?
                        """,
                        successTx.getTransactionId());
                assertEquals(1, successAudits.size());
                assertEquals(iterationAccountId,
                        ((Number) successAudits.get(0).get("account_id")).longValue());
                assertEquals("WITHDRAWAL", successAudits.get(0).get("action"));
                assertEquals("SUCCESS", successAudits.get(0).get("result"));

                List<Map<String, Object>> rejectedAudits = jdbcTemplate.queryForList(
                        """
                        SELECT account_id, action, result, reason
                        FROM transaction_audit_logs
                        WHERE transaction_id = ?
                        """,
                        rejectedTx.getTransactionId());
                assertEquals(1, rejectedAudits.size());
                assertEquals(iterationAccountId,
                        ((Number) rejectedAudits.get(0).get("account_id")).longValue());
                assertEquals("WITHDRAWAL", rejectedAudits.get(0).get("action"));
                assertEquals("REJECTED", rejectedAudits.get(0).get("result"));
                assertEquals(expectedRejectionReason,
                        rejectedAudits.get(0).get("reason"));
            } finally {
                start.countDown();
                executor.shutdownNow();
                executor.awaitTermination(10, TimeUnit.SECONDS);
            }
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

    @Test
    void customerTransactionHistoryDeduplicatesSelfTransfersAndPreservesPagination() {
        Customer owner = customerRepository.findById(customerId).orElseThrow();
        Account secondAccount = createAccount(
                owner, AccountType.CURRENT, new BigDecimal("5000.00"));
        secondAccount = accountRepository.saveAndFlush(secondAccount);
        String firstAccountNumber = accountRepository.findById(accountId)
                .orElseThrow().getAccountNumber();

        Customer otherCustomer = new Customer();
        otherCustomer.setFirstName("Other");
        otherCustomer.setLastName("Owner");
        otherCustomer.setEmail(UUID.randomUUID() + "@test.com");
        otherCustomer.setPhone("9999999997");
        otherCustomer.setStatus(CustomerStatus.ACTIVE);
        otherCustomer = customerRepository.saveAndFlush(otherCustomer);
        testCustomerIds.add(otherCustomer.getCustomerId());
        Account otherAccount = createAccount(
                otherCustomer, AccountType.SAVINGS, new BigDecimal("4000.00"));
        otherAccount = accountRepository.saveAndFlush(otherAccount);

        CustomerTransactionResponse deposit = customerTransactionService.deposit(
                customerId,
                new TransactionRequest(
                        accountId, "HIST-DEP-" + UUID.randomUUID(),
                        new BigDecimal("200.00")));
        CustomerTransactionResponse withdrawal = customerTransactionService.withdraw(
                customerId,
                new TransactionRequest(
                        accountId, "HIST-WD-" + UUID.randomUUID(),
                        new BigDecimal("100.00")));
        CustomerTransactionResponse selfTransfer = customerTransactionService.transfer(
                customerId,
                new TransferRequest(
                        accountId,
                        secondAccount.getAccountNumber(),
                        "HIST-SELF-" + UUID.randomUUID(),
                        new BigDecimal("300.00")));
        CustomerTransactionResponse incomingTransfer = customerTransactionService.transfer(
                otherCustomer.getCustomerId(),
                new TransferRequest(
                        otherAccount.getAccountId(),
                        firstAccountNumber,
                        "HIST-IN-" + UUID.randomUUID(),
                        new BigDecimal("150.00")));

        // Verify pagination without double-counting self-transfer
        PageRequest page0Req = PageRequest.of(
                0, 2, Sort.by(Sort.Direction.DESC, "createdAt"));
        PageRequest page1Req = PageRequest.of(
                1, 2, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Transaction> page0 =
                transactionRepository.findByCustomerId(customerId, page0Req);
        Page<Transaction> page1 =
                transactionRepository.findByCustomerId(customerId, page1Req);

        assertEquals(4, page0.getTotalElements());
        assertEquals(2, page0.getTotalPages());
        assertEquals(2, page0.getContent().size());
        assertEquals(2, page1.getContent().size());

        List<Long> descIds = new ArrayList<>();
        page0.getContent().forEach(t -> descIds.add(t.getTransactionId()));
        page1.getContent().forEach(t -> descIds.add(t.getTransactionId()));
        assertEquals(4, descIds.stream().distinct().count());
        assertEquals(
                List.of(
                        incomingTransfer.transactionId(),
                        selfTransfer.transactionId(),
                        withdrawal.transactionId(),
                        deposit.transactionId()),
                descIds);

        // Verify ASC ordering works as well
        Page<Transaction> ascPage = transactionRepository.findByCustomerId(
                customerId, PageRequest.of(0, 4, Sort.by(Sort.Direction.ASC, "createdAt")));
        assertEquals(
                List.of(
                        deposit.transactionId(),
                        withdrawal.transactionId(),
                        selfTransfer.transactionId(),
                        incomingTransfer.transactionId()),
                ascPage.getContent().stream().map(Transaction::getTransactionId).toList());

        // Verify filtered search by type, status, and reference substring
        Page<Transaction> filtered = transactionRepository.findCustomerTransactions(
                customerId,
                TransactionType.TRANSFER,
                TransactionStatus.SUCCESS,
                selfTransfer.transactionReference().substring(0, 12).toLowerCase(),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt")));
        assertTrue(filtered.getContent().stream()
                .anyMatch(t -> t.getTransactionId().equals(selfTransfer.transactionId())));
        assertTrue(filtered.getContent().stream()
                .allMatch(t -> t.getTransactionType() == TransactionType.TRANSFER
                        && t.getStatus() == TransactionStatus.SUCCESS));

        // Verify customer isolation: otherCustomer only sees the incoming transfer
        Page<Transaction> otherHistory = transactionRepository.findByCustomerId(
                otherCustomer.getCustomerId(),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt")));
        assertEquals(1, otherHistory.getTotalElements());
        assertEquals(incomingTransfer.transactionId(),
                otherHistory.getContent().get(0).getTransactionId());
    }

    @Test
    void rejectedCrossCustomerTransferVisibleToSenderAndHiddenFromRecipient() {
        Customer recipientOwner = customerRepository.findById(customerId).orElseThrow();
        String recipientAccountNumber = accountRepository.findById(accountId)
                .orElseThrow().getAccountNumber();

        Customer senderOwner = new Customer();
        senderOwner.setFirstName("Sender");
        senderOwner.setLastName("User");
        senderOwner.setEmail(UUID.randomUUID() + "@test.com");
        senderOwner.setPhone("9999999996");
        senderOwner.setStatus(CustomerStatus.ACTIVE);
        senderOwner = customerRepository.saveAndFlush(senderOwner);
        testCustomerIds.add(senderOwner.getCustomerId());
        Account senderAccount = createAccount(
                senderOwner, AccountType.SAVINGS, new BigDecimal("500.00"));
        senderAccount = accountRepository.saveAndFlush(senderAccount);

        // Insufficient-balance transfer from sender to recipient is REJECTED
        Long senderCustomerId = senderOwner.getCustomerId();
        Long senderAccountId = senderAccount.getAccountId();
        assertThrows(
                InsufficientBalanceException.class,
                () -> customerTransactionService.transfer(
                        senderCustomerId,
                        new TransferRequest(
                                senderAccountId,
                                recipientAccountNumber,
                                "HIST-REJ-TRANSFER-" + UUID.randomUUID(),
                                new BigDecimal("999.00"))));

        // Genuine successful transfer from sender to recipient
        CustomerTransactionResponse successfulTransfer = customerTransactionService.transfer(
                senderCustomerId,
                new TransferRequest(
                        senderAccountId,
                        recipientAccountNumber,
                        "HIST-OK-TRANSFER-" + UUID.randomUUID(),
                        new BigDecimal("100.00")));

        Page<Transaction> senderDesc = transactionRepository.findByCustomerId(
                senderCustomerId,
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt")));
        Page<Transaction> recipientDesc = transactionRepository.findByCustomerId(
                recipientOwner.getCustomerId(),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt")));
        Page<Transaction> recipientAsc = transactionRepository.findByCustomerId(
                recipientOwner.getCustomerId(),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "createdAt")));

        assertEquals(2, senderDesc.getTotalElements());
        assertEquals(1, recipientDesc.getTotalElements());
        assertEquals(1, recipientAsc.getTotalElements());
        assertEquals(successfulTransfer.transactionId(),
                recipientDesc.getContent().get(0).getTransactionId());
        assertEquals(successfulTransfer.transactionId(),
                recipientAsc.getContent().get(0).getTransactionId());
    }

    @Test
    void failedIncomingTransferHiddenFromRecipientWhileEmptyHistoryAndMultiPageWork() {
        Customer recipientOwner = customerRepository.findById(customerId).orElseThrow();
        Customer senderOwner = new Customer();
        senderOwner.setFirstName("FailedSender");
        senderOwner.setLastName("User");
        senderOwner.setEmail(UUID.randomUUID() + "@test.com");
        senderOwner.setPhone("9999999995");
        senderOwner.setStatus(CustomerStatus.ACTIVE);
        senderOwner = customerRepository.saveAndFlush(senderOwner);
        testCustomerIds.add(senderOwner.getCustomerId());
        Account senderAccount = createAccount(
                senderOwner, AccountType.SAVINGS, new BigDecimal("1000.00"));
        senderAccount = accountRepository.saveAndFlush(senderAccount);

        Customer emptyCustomer = new Customer();
        emptyCustomer.setFirstName("Empty");
        emptyCustomer.setLastName("History");
        emptyCustomer.setEmail(UUID.randomUUID() + "@test.com");
        emptyCustomer.setPhone("9999999994");
        emptyCustomer.setStatus(CustomerStatus.ACTIVE);
        emptyCustomer = customerRepository.saveAndFlush(emptyCustomer);
        testCustomerIds.add(emptyCustomer.getCustomerId());

        // 1. Empty history returns 0 elements cleanly
        Page<Transaction> emptyPage = transactionRepository.findByCustomerId(
                emptyCustomer.getCustomerId(),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt")));
        assertEquals(0, emptyPage.getTotalElements());
        assertTrue(emptyPage.getContent().isEmpty());

        // 2. FAILED outgoing transfer (sender -> recipient) must be hidden from recipient
        jdbcTemplate.update(
                """
                INSERT INTO transactions
                    (transaction_reference, idempotency_key, from_account_id,
                     to_account_id, transaction_type, amount, status, failure_reason)
                VALUES (?, ?, ?, ?, 'TRANSFER', 125.00, 'FAILED', 'Gateway failure')
                """,
                "FAIL-TR-" + UUID.randomUUID().toString().replace("-", "")
                        .substring(0, 12),
                "FAIL-IDEM-" + UUID.randomUUID(),
                senderAccount.getAccountId(),
                accountId);

        // 3. FAILED deposit on recipient's own account IS visible to recipient
        jdbcTemplate.update(
                """
                INSERT INTO transactions
                    (transaction_reference, idempotency_key, from_account_id,
                     to_account_id, transaction_type, amount, status, failure_reason)
                VALUES (?, ?, NULL, ?, 'DEPOSIT', 75.00, 'FAILED', 'Deposit channel error')
                """,
                "FAIL-DEP-" + UUID.randomUUID().toString().replace("-", "")
                        .substring(0, 12),
                "FAIL-DEP-IDEM-" + UUID.randomUUID(),
                accountId);

        Page<Transaction> senderHistory = transactionRepository.findByCustomerId(
                senderOwner.getCustomerId(),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt")));
        Page<Transaction> recipientHistory = transactionRepository.findByCustomerId(
                recipientOwner.getCustomerId(),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt")));

        assertEquals(1, senderHistory.getTotalElements());
        assertEquals("TRANSFER",
                senderHistory.getContent().get(0).getTransactionType().name());
        assertEquals(1, recipientHistory.getTotalElements());
        assertEquals("DEPOSIT",
                recipientHistory.getContent().get(0).getTransactionType().name());

        // 4. Add second owned account + mixed Branch 1 & Branch 2 records with equal timestamps
        Long recipientOwnerId = recipientOwner.getCustomerId();
        Long senderOwnerId = senderOwner.getCustomerId();
        Long senderAccountId = senderAccount.getAccountId();
        String senderAccountNumber = senderAccount.getAccountNumber();
        Account recipientSecond = createAccount(
                recipientOwner, AccountType.CURRENT, new BigDecimal("3000.00"));
        recipientSecond = accountRepository.saveAndFlush(recipientSecond);
        String recipientFirstNumber = accountRepository.findById(accountId)
                .orElseThrow().getAccountNumber();

        customerTransactionService.deposit(
                recipientOwnerId,
                new TransactionRequest(accountId, "MP-DEP-1-" + UUID.randomUUID(),
                        new BigDecimal("100.00")));
        customerTransactionService.withdraw(
                recipientOwnerId,
                new TransactionRequest(accountId, "MP-WD-1-" + UUID.randomUUID(),
                        new BigDecimal("50.00")));
        // Self-transfer (both endpoints belong to recipientOwner -> must appear once)
        customerTransactionService.transfer(
                recipientOwnerId,
                new TransferRequest(accountId, recipientSecond.getAccountNumber(),
                        "MP-SELF-1-" + UUID.randomUUID(), new BigDecimal("200.00")));
        // Incoming SUCCESS transfer from sender -> visible to recipient
        customerTransactionService.transfer(
                senderOwnerId,
                new TransferRequest(senderAccountId,
                        recipientFirstNumber, "MP-IN-OK-1-" + UUID.randomUUID(),
                        new BigDecimal("40.00")));
        // Rejected outgoing transfer from recipient -> visible to recipient
        assertThrows(InsufficientBalanceException.class, () ->
                customerTransactionService.transfer(
                        recipientOwnerId,
                        new TransferRequest(accountId,
                                senderAccountNumber,
                                "MP-OUT-REJ-1-" + UUID.randomUUID(),
                                new BigDecimal("999999.00"))));
        // Another incoming REJECTED transfer from sender -> hidden from recipient
        assertThrows(InsufficientBalanceException.class, () ->
                customerTransactionService.transfer(
                        senderOwnerId,
                        new TransferRequest(senderAccountId,
                                recipientFirstNumber,
                                "MP-IN-REJ-1-" + UUID.randomUUID(),
                                new BigDecimal("999999.00"))));
        customerTransactionService.deposit(
                recipientOwnerId,
                new TransactionRequest(recipientSecond.getAccountId(),
                        "MP-DEP-2-" + UUID.randomUUID(), new BigDecimal("80.00")));
        customerTransactionService.withdraw(
                recipientOwnerId,
                new TransactionRequest(recipientSecond.getAccountId(),
                        "MP-WD-2-" + UUID.randomUUID(), new BigDecimal("30.00")));

        // Normalize timestamps identically to prove transaction_id tie-breaking across pages 0, 1, 2
        jdbcTemplate.update(
                """
                UPDATE transactions
                SET created_at = TIMESTAMP '2026-12-14 10:00:00'
                WHERE from_account_id IN (?, ?) OR to_account_id IN (?, ?)
                """,
                accountId, recipientSecond.getAccountId(),
                accountId, recipientSecond.getAccountId());

        // Total visible for recipient: 1 (FAILED deposit) + 7 new = 8 (2 hidden incoming transfers)
        Page<Transaction> p0 = transactionRepository.findByCustomerId(
                recipientOwnerId,
                PageRequest.of(0, 3, Sort.by(Sort.Direction.DESC, "createdAt")));
        Page<Transaction> p1 = transactionRepository.findByCustomerId(
                recipientOwnerId,
                PageRequest.of(1, 3, Sort.by(Sort.Direction.DESC, "createdAt")));
        Page<Transaction> p2 = transactionRepository.findByCustomerId(
                recipientOwnerId,
                PageRequest.of(2, 3, Sort.by(Sort.Direction.DESC, "createdAt")));
        Page<Transaction> p3OutOfRange = transactionRepository.findByCustomerId(
                recipientOwnerId,
                PageRequest.of(3, 3, Sort.by(Sort.Direction.DESC, "createdAt")));

        assertEquals(8, p0.getTotalElements());
        assertEquals(3, p0.getTotalPages());
        assertEquals(3, p0.getContent().size());
        assertEquals(3, p1.getContent().size());
        assertEquals(2, p2.getContent().size());
        assertTrue(p3OutOfRange.getContent().isEmpty());
        assertEquals(8, p3OutOfRange.getTotalElements());

        List<Long> allDescIds = new ArrayList<>();
        p0.getContent().forEach(t -> allDescIds.add(t.getTransactionId()));
        p1.getContent().forEach(t -> allDescIds.add(t.getTransactionId()));
        p2.getContent().forEach(t -> allDescIds.add(t.getTransactionId()));
        assertEquals(8, allDescIds.stream().distinct().count());
        for (int i = 1; i < allDescIds.size(); i++) {
            assertTrue(allDescIds.get(i - 1) > allDescIds.get(i),
                    "Expected descending transaction_id order on equal created_at timestamps");
        }

        // Verify ASC order across pages 0..2 is exact reverse of DESC
        List<Long> allAscIds = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            transactionRepository.findByCustomerId(
                    recipientOwner.getCustomerId(),
                    PageRequest.of(page, 3, Sort.by(Sort.Direction.ASC, "createdAt")))
                    .getContent()
                    .forEach(t -> allAscIds.add(t.getTransactionId()));
        }
        assertEquals(8, allAscIds.stream().distinct().count());
        List<Long> reversedDesc = new ArrayList<>(allDescIds);
        java.util.Collections.reverse(reversedDesc);
        assertEquals(reversedDesc, allAscIds);
    }
}
