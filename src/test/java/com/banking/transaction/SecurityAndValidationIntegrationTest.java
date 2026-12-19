package com.banking.transaction;

import com.banking.transaction.config.TestDatabaseSafetyInitializer;
import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.CustomerStatus;
import com.banking.transaction.entity.User;
import com.banking.transaction.entity.UserRole;
import com.banking.transaction.repository.AccountApplicationRepository;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.CustomerRepository;
import com.banking.transaction.repository.UserRepository;
import com.banking.transaction.service.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ContextConfiguration(initializers = TestDatabaseSafetyInitializer.class)
class SecurityAndValidationIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private AccountApplicationRepository applicationRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockMvc mockMvc;
    private String customerToken;
    private String adminToken;
    private Long customerAccountId;
    private Long otherCustomerAccountId;
    private Long customerId;
    private Long otherCustomerId;
    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdCustomerIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
        createdUserIds.clear();
        createdCustomerIds.clear();

        Customer alice = createCustomer("Alice", "One");
        customerId = alice.getCustomerId();
        User aliceUser = createUser(alice.getEmail(), UserRole.CUSTOMER, alice);
        customerToken = jwtService.generateToken(asUserDetails(aliceUser));
        customerAccountId = createAccount(alice, new BigDecimal("5000.00"))
                .getAccountId();

        Customer bob = createCustomer("Bob", "Two");
        otherCustomerId = bob.getCustomerId();
        otherCustomerAccountId = createAccount(bob, new BigDecimal("8000.00"))
                .getAccountId();

        String adminEmail = "admin-" + UUID.randomUUID() + "@test.com";
        User adminUser = createUser(adminEmail, UserRole.ADMIN, null);
        adminToken = jwtService.generateToken(asUserDetails(adminUser));
    }

    @AfterEach
    void cleanUp() {
        for (Long id : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE user_id = ?", id);
        }
        for (Long id : createdCustomerIds) {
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
            jdbcTemplate.update("DELETE FROM account_applications WHERE customer_id = ?", id);
            jdbcTemplate.update("DELETE FROM customers WHERE customer_id = ?", id);
        }
    }

    @Test
    void unauthenticatedRequestsToProtectedEndpointsReturnUnauthorized()
            throws Exception {
        mockMvc.perform(get("/api/customer/dashboard"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/simulation/benchmarks"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidBlankAndExpiredTokensReturnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/customer/dashboard")
                        .header("Authorization", "Bearer   "))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/customer/dashboard")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());

        JwtService expiredJwtService = new JwtService();
        String secret = Base64.getEncoder().encodeToString(
                "01234567890123456789012345678901".getBytes());
        ReflectionTestUtils.setField(expiredJwtService, "secretKey", secret);
        ReflectionTestUtils.setField(expiredJwtService, "jwtExpiration", -1_000L);
        String expiredToken = expiredJwtService.generateToken(
                org.springframework.security.core.userdetails.User
                        .withUsername("expired@test.com")
                        .password("irrelevant")
                        .roles("CUSTOMER")
                        .build());

        mockMvc.perform(get("/api/customer/dashboard")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void enforcesRoleSeparationBetweenCustomerAndAdminEndpoints()
            throws Exception {
        mockMvc.perform(get("/api/admin/dashboard")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/simulation/benchmarks")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/simulation/run")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/simulation/run")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/customer/dashboard")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanFreezeAndUnfreezeAccountAndFrozenAccountCannotTransact()
            throws Exception {
        Account customerAccount = accountRepository.findById(customerAccountId)
                .orElseThrow();
        Account otherAccount = accountRepository.findById(otherCustomerAccountId)
                .orElseThrow();

        // Unauthenticated requests are rejected
        mockMvc.perform(patch("/api/admin/accounts/{id}/freeze", customerAccountId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/admin/accounts/{id}/unfreeze", customerAccountId))
                .andExpect(status().isUnauthorized());

        // Customers cannot freeze or unfreeze accounts
        mockMvc.perform(patch("/api/admin/accounts/{id}/freeze", customerAccountId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/accounts/{id}/unfreeze", customerAccountId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // Admin freezes the customer's bank account
        mockMvc.perform(patch("/api/admin/accounts/{id}/freeze", customerAccountId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(customerAccountId))
                .andExpect(jsonPath("$.status").value("FROZEN"));

        assertEquals(AccountStatus.FROZEN,
                accountRepository.findById(customerAccountId)
                        .orElseThrow().getStatus());

        // Freezing an already frozen account returns 409 Conflict
        mockMvc.perform(patch("/api/admin/accounts/{id}/freeze", customerAccountId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());

        // Frozen account cannot deposit, withdraw, or transfer
        String frozenDepositKey = "FROZEN-DEP-" + UUID.randomUUID();
        mockMvc.perform(post("/api/customer/transactions/deposit")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": %d,
                                  "idempotencyKey": "%s",
                                  "amount": 100.00
                                }
                                """.formatted(customerAccountId, frozenDepositKey)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("frozen")));

        // Retrying with the same idempotency key replays rejection without duplicates
        mockMvc.perform(post("/api/customer/transactions/deposit")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": %d,
                                  "idempotencyKey": "%s",
                                  "amount": 100.00
                                }
                                """.formatted(customerAccountId, frozenDepositKey)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("frozen")));

        mockMvc.perform(post("/api/customer/transactions/withdraw")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": %d,
                                  "idempotencyKey": "FROZEN-WD-%s",
                                  "amount": 100.00
                                }
                                """.formatted(customerAccountId, UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("frozen")));

        String frozenSourceTransferKey = "FROZEN-TR-SRC-" + UUID.randomUUID();
        mockMvc.perform(post("/api/customer/transactions/transfer")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": %d,
                                  "toAccountNumber": "%s",
                                  "idempotencyKey": "%s",
                                  "amount": 100.00
                                }
                                """.formatted(
                                customerAccountId,
                                otherAccount.getAccountNumber(),
                                frozenSourceTransferKey)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("frozen")));

        // Active account transferring to a frozen destination is also rejected
        Customer bob = customerRepository.findById(otherCustomerId)
                .orElseThrow();
        User bobUser = createUser(bob.getEmail(), UserRole.CUSTOMER, bob);
        String bobToken = jwtService.generateToken(asUserDetails(bobUser));

        mockMvc.perform(post("/api/customer/transactions/transfer")
                        .header("Authorization", "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": %d,
                                  "toAccountNumber": "%s",
                                  "idempotencyKey": "FROZEN-TR-DST-%s",
                                  "amount": 100.00
                                }
                                """.formatted(
                                otherCustomerAccountId,
                                customerAccount.getAccountNumber(),
                                UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("frozen")));

        // Sender sees her 3 rejected attempts; recipient does not see incoming rejected transfers
        mockMvc.perform(get("/api/customer/transactions")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[*].status",
                        org.hamcrest.Matchers.everyItem(
                                org.hamcrest.Matchers.is("REJECTED"))))
                .andExpect(jsonPath("$.content[0].failureReason")
                        .value("Account is frozen"));

        mockMvc.perform(get("/api/customer/transactions")
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.content[0].fromAccountNumber")
                        .value(otherAccount.getAccountNumber()))
                .andExpect(jsonPath("$.content[0].failureReason")
                        .value("Destination account is frozen"));

        mockMvc.perform(get("/api/customer/dashboard")
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recentTransactions.length()").value(1))
                .andExpect(jsonPath("$.recentTransactions[0].fromAccountNumber")
                        .value(otherAccount.getAccountNumber()));

        Integer persistedFrozenAttempts = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transactions WHERE idempotency_key = ?",
                Integer.class,
                frozenDepositKey);
        assertEquals(1, persistedFrozenAttempts);

        Integer auditCountForFrozenDeposit = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM transaction_audit_logs a
                JOIN transactions t ON t.transaction_id = a.transaction_id
                WHERE t.idempotency_key = ? AND a.result = 'REJECTED'
                """,
                Integer.class,
                frozenDepositKey);
        assertEquals(1, auditCountForFrozenDeposit);

        Integer auditCountForRejectedTransfer = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM transaction_audit_logs a
                JOIN transactions t ON t.transaction_id = a.transaction_id
                WHERE t.idempotency_key = ?
                  AND a.result = 'REJECTED'
                  AND t.from_account_id = ?
                  AND t.to_account_id = ?
                """,
                Integer.class,
                frozenSourceTransferKey,
                customerAccountId,
                otherCustomerAccountId);
        assertEquals(2, auditCountForRejectedTransfer);

        // Admin audit visibility and authorization remain intact
        mockMvc.perform(get("/api/admin/transactions")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/transactions")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.fromAccountNumber == '%s' && @.toAccountNumber == '%s' && @.status == 'REJECTED')]"
                        .formatted(
                                customerAccount.getAccountNumber(),
                                otherAccount.getAccountNumber()))
                        .isNotEmpty());

        Integer failedTableRowsForRejected = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM failed_transactions ft
                JOIN transactions t ON t.transaction_id = ft.transaction_id
                WHERE t.from_account_id = ? OR t.to_account_id = ?
                """,
                Integer.class,
                customerAccountId,
                customerAccountId);
        assertEquals(0, failedTableRowsForRejected);

        assertEquals(new BigDecimal("5000.00"),
                accountRepository.findById(customerAccountId)
                        .orElseThrow().getBalance());
        assertEquals(new BigDecimal("8000.00"),
                accountRepository.findById(otherCustomerAccountId)
                        .orElseThrow().getBalance());

        // Admin unfreezes the account
        mockMvc.perform(patch("/api/admin/accounts/{id}/unfreeze", customerAccountId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(customerAccountId))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertEquals(AccountStatus.ACTIVE,
                accountRepository.findById(customerAccountId)
                        .orElseThrow().getStatus());

        // Unfreezing an already active account returns 409 Conflict
        mockMvc.perform(patch("/api/admin/accounts/{id}/unfreeze", customerAccountId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());

        // Once unfrozen, deposits, withdrawals, and transfers work normally
        mockMvc.perform(post("/api/customer/transactions/deposit")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": %d,
                                  "idempotencyKey": "ACTIVE-DEP-%s",
                                  "amount": 500.00
                                }
                                """.formatted(customerAccountId, UUID.randomUUID())))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/customer/transactions/withdraw")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": %d,
                                  "idempotencyKey": "ACTIVE-WD-%s",
                                  "amount": 200.00
                                }
                                """.formatted(customerAccountId, UUID.randomUUID())))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/customer/transactions/transfer")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": %d,
                                  "toAccountNumber": "%s",
                                  "idempotencyKey": "ACTIVE-TR-%s",
                                  "amount": 300.00
                                }
                                """.formatted(
                                customerAccountId,
                                otherAccount.getAccountNumber(),
                                UUID.randomUUID())))
                .andExpect(status().isCreated());

        assertEquals(new BigDecimal("5000.00"),
                accountRepository.findById(customerAccountId)
                        .orElseThrow().getBalance());
        assertEquals(new BigDecimal("8300.00"),
                accountRepository.findById(otherCustomerAccountId)
                        .orElseThrow().getBalance());

        // Recipient sees genuinely successful incoming transfer, but still not Alice's rejected outgoing transfer
        mockMvc.perform(get("/api/customer/transactions")
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].status").value("SUCCESS"))
                .andExpect(jsonPath("$.content[0].fromAccountNumber")
                        .value(customerAccount.getAccountNumber()))
                .andExpect(jsonPath("$.content[0].toAccountNumber")
                        .value(otherAccount.getAccountNumber()))
                .andExpect(jsonPath("$.content[1].status").value("REJECTED"))
                .andExpect(jsonPath("$.content[1].fromAccountNumber")
                        .value(otherAccount.getAccountNumber()));
    }

    @Test
    void insufficientBalanceAndInactiveAccountRejectionsAreVisibleInCustomerHistory()
            throws Exception {
        // Insufficient balance withdrawal
        mockMvc.perform(post("/api/customer/transactions/withdraw")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": %d,
                                  "idempotencyKey": "INSUFF-WD-%s",
                                  "amount": 9999.00
                                }
                                """.formatted(customerAccountId, UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message",
                        containsString("Insufficient balance")));

        // Mark account INACTIVE and verify attempted deposit is persisted as REJECTED
        Account customerAccount = accountRepository.findById(customerAccountId)
                .orElseThrow();
        customerAccount.setStatus(AccountStatus.INACTIVE);
        accountRepository.saveAndFlush(customerAccount);

        mockMvc.perform(post("/api/customer/transactions/deposit")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": %d,
                                  "idempotencyKey": "INACTIVE-DEP-%s",
                                  "amount": 100.00
                                }
                                """.formatted(customerAccountId, UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Account is not active"));

        mockMvc.perform(get("/api/customer/transactions")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[?(@.status == 'REJECTED')].failureReason",
                        org.hamcrest.Matchers.hasItems(
                                containsString("Insufficient balance"),
                                containsString("Account is not active"))));

        assertEquals(new BigDecimal("5000.00"),
                accountRepository.findById(customerAccountId)
                        .orElseThrow().getBalance());
    }

    @Test
    void customerTransactionHistoryPaginationDashboardLatestAndVisibility()
            throws Exception {
        Customer bob = customerRepository.findById(otherCustomerId).orElseThrow();
        User bobUser = createUser(bob.getEmail(), UserRole.CUSTOMER, bob);
        String bobToken = jwtService.generateToken(asUserDetails(bobUser));
        Account aliceAccount = accountRepository.findById(customerAccountId)
                .orElseThrow();

        // Create 12 deposits/withdrawals + 1 rejected withdrawal for Alice (13 total)
        for (int i = 0; i < 6; i++) {
            mockMvc.perform(post("/api/customer/transactions/deposit")
                            .header("Authorization", "Bearer " + customerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "accountId": %d,
                                      "idempotencyKey": "PAGE-DEP-%d-%s",
                                      "amount": 100.00
                                    }
                                    """.formatted(
                                    customerAccountId, i, UUID.randomUUID())))
                    .andExpect(status().isCreated());
            mockMvc.perform(post("/api/customer/transactions/withdraw")
                            .header("Authorization", "Bearer " + customerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "accountId": %d,
                                      "idempotencyKey": "PAGE-WD-%d-%s",
                                      "amount": 50.00
                                    }
                                    """.formatted(
                                    customerAccountId, i, UUID.randomUUID())))
                    .andExpect(status().isCreated());
        }

        // Bob sends a REJECTED transfer to Alice (hidden from Alice)
        mockMvc.perform(post("/api/customer/transactions/transfer")
                        .header("Authorization", "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": %d,
                                  "toAccountNumber": "%s",
                                  "idempotencyKey": "PAGE-BOB-REJ-%s",
                                  "amount": 99999.00
                                }
                                """.formatted(
                                otherCustomerAccountId,
                                aliceAccount.getAccountNumber(),
                                UUID.randomUUID())))
                .andExpect(status().isBadRequest());

        // Bob sends a genuine SUCCESS transfer to Alice (visible to Alice -> 13th for Alice)
        mockMvc.perform(post("/api/customer/transactions/transfer")
                        .header("Authorization", "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": %d,
                                  "toAccountNumber": "%s",
                                  "idempotencyKey": "PAGE-BOB-OK-%s",
                                  "amount": 25.00
                                }
                                """.formatted(
                                otherCustomerAccountId,
                                aliceAccount.getAccountNumber(),
                                UUID.randomUUID())))
                .andExpect(status().isCreated());

        // Persist a FAILED transaction row for Alice to confirm FAILED status + reason visibility
        jdbcTemplate.update(
                """
                INSERT INTO transactions
                    (transaction_reference, idempotency_key, from_account_id,
                     to_account_id, transaction_type, amount, status, failure_reason)
                VALUES (?, ?, ?, NULL, 'WITHDRAWAL', 75.00, 'FAILED', 'Simulated processing failure')
                """,
                "TXN-FAIL-" + UUID.randomUUID().toString().replace("-", "")
                        .substring(0, 12),
                "PAGE-FAIL-" + UUID.randomUUID(),
                customerAccountId);

        // Final REJECTED withdrawal becomes Alice's single latest transaction (15th total)
        mockMvc.perform(post("/api/customer/transactions/withdraw")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": %d,
                                  "idempotencyKey": "PAGE-LATEST-REJ-%s",
                                  "amount": 99999.00
                                }
                                """.formatted(customerAccountId, UUID.randomUUID())))
                .andExpect(status().isBadRequest());

        // Default size must be 10, ordered created_at DESC, transaction_id DESC
        String page0Json = mockMvc.perform(get("/api/customer/transactions")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(15))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.content.length()").value(10))
                .andExpect(jsonPath("$.content[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.content[0].failureReason",
                        containsString("Insufficient balance")))
                .andExpect(jsonPath("$.content[1].status").value("FAILED"))
                .andExpect(jsonPath("$.content[1].failureReason")
                        .value("Simulated processing failure"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        // Page 1 returns remaining 5 without duplicates or gaps
        String page1Json = mockMvc.perform(get("/api/customer/transactions")
                        .param("page", "1")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(15))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.content.length()").value(5))
                .andReturn()
                .getResponse()
                .getContentAsString();

        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var page0Node = mapper.readTree(page0Json);
        var page1Node = mapper.readTree(page1Json);
        List<Long> allIds = new ArrayList<>();
        page0Node.get("content").forEach(n -> allIds.add(n.get("transactionId").asLong()));
        page1Node.get("content").forEach(n -> allIds.add(n.get("transactionId").asLong()));
        assertEquals(15, allIds.stream().distinct().count());
        for (int i = 1; i < allIds.size(); i++) {
            assertEquals(true, allIds.get(i - 1) > allIds.get(i),
                    "Expected descending transactionId order even on matching timestamps");
        }

        // Out-of-range page handled gracefully
        mockMvc.perform(get("/api/customer/transactions")
                        .param("page", "99")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(15))
                .andExpect(jsonPath("$.totalPages").value(2));

        // Filters + pagination combined (type=DEPOSIT, size=4 -> 6 total across 2 pages)
        mockMvc.perform(get("/api/customer/transactions")
                        .param("type", "DEPOSIT")
                        .param("size", "4")
                        .param("page", "1")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(6))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[*].transactionType",
                        org.hamcrest.Matchers.everyItem(
                                org.hamcrest.Matchers.is("DEPOSIT"))));

        // Empty search result
        mockMvc.perform(get("/api/customer/transactions")
                        .param("reference", "NO-SUCH-REF-999")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));

        // Cross-customer isolation: Bob sees only Bob's 2 transfers, never Alice's deposits/withdrawals
        mockMvc.perform(get("/api/customer/transactions")
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // Dashboard Overview returns ONLY the single latest transaction
        long expectedLatestId = page0Node.get("content").get(0)
                .get("transactionId").asLong();
        mockMvc.perform(get("/api/customer/dashboard")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recentTransactions.length()").value(1))
                .andExpect(jsonPath("$.recentTransactions[0].transactionId")
                        .value(expectedLatestId))
                .andExpect(jsonPath("$.recentTransactions[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.recentTransactions[0].failureReason",
                        containsString("Insufficient balance")));
    }

    @Test
    void customerCannotTransactOnAnotherCustomersAccount() throws Exception {
        String body = """
                {
                  "accountId": %d,
                  "idempotencyKey": "UNAUTH-%s",
                  "amount": 100.00
                }
                """.formatted(otherCustomerAccountId, UUID.randomUUID());

        mockMvc.perform(post("/api/customer/transactions/withdraw")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(new BigDecimal("8000.00"),
                accountRepository.findById(otherCustomerAccountId)
                        .orElseThrow().getBalance());
    }

    @Test
    void rejectsInvalidDtoPayloadsWithoutExposingStackTraces() throws Exception {
        // Negative amount & blank idempotency key
        mockMvc.perform(post("/api/customer/transactions/deposit")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": %d,
                                  "idempotencyKey": "   ",
                                  "amount": -50.00
                                }
                                """.formatted(customerAccountId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.message", not(containsString("Exception"))));

        // Invalid decimal precision (3 fraction digits)
        mockMvc.perform(post("/api/customer/transactions/deposit")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": %d,
                                  "idempotencyKey": "BAD-SCALE-%s",
                                  "amount": 10.001
                                }
                                """.formatted(customerAccountId, UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("amount")));

        // Invalid enum value in JSON body
        mockMvc.perform(post("/api/customer/applications")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountType": "INVALID_TYPE"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());

        // Invalid registration phone & short password
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "firstName": "Test",
                                  "lastName": "User",
                                  "email": "invalid-reg-%s@test.com",
                                  "phone": "12345",
                                  "password": "short"
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void adminCanApproveAndRejectApplicationsOverHttp() throws Exception {
        AccountApplication toApprove = new AccountApplication();
        toApprove.setCustomer(customerRepository.findById(customerId).orElseThrow());
        toApprove.setAccountType(AccountType.SAVINGS);
        toApprove.setStatus(AccountApplicationStatus.PENDING);
        toApprove.setApplicationReference("APP-" + UUID.randomUUID());
        toApprove = applicationRepository.saveAndFlush(toApprove);

        AccountApplication toReject = new AccountApplication();
        toReject.setCustomer(customerRepository.findById(customerId).orElseThrow());
        toReject.setAccountType(AccountType.CURRENT);
        toReject.setStatus(AccountApplicationStatus.PENDING);
        toReject.setApplicationReference("APP-" + UUID.randomUUID());
        toReject = applicationRepository.saveAndFlush(toReject);

        mockMvc.perform(patch("/api/admin/applications/{id}/approve",
                        toApprove.getApplicationId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.accountNumber").isNotEmpty());

        mockMvc.perform(patch("/api/admin/applications/{id}/reject",
                        toReject.getApplicationId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "Incomplete KYC documents"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason")
                        .value("Incomplete KYC documents"));
    }

    @Test
    void adminAccountsAndTransactionsPaginationSortingFiltersAndAuthorization()
            throws Exception {
        // 1. Authorization checks: 401 unauthenticated, 403 CUSTOMER
        mockMvc.perform(get("/api/admin/accounts/paged"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/accounts/summary"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/transactions/paged"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/transactions/summary"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/accounts/paged")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/accounts/summary")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/transactions/paged")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/transactions/summary")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // 2. Create 11 additional accounts for a uniquely named customer (spanning 2+ pages at size=10)
        String uniqueTag = UUID.randomUUID().toString().substring(0, 8);
        Customer searchedCustomer = createCustomer("FilterTag", uniqueTag);
        List<Account> extraAccounts = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            Account acct = createAccount(
                    searchedCustomer,
                    new BigDecimal(1000 + i * 100 + ".00"));
            if (i < 2) {
                acct.setStatus(AccountStatus.FROZEN);
                acct = accountRepository.saveAndFlush(acct);
            } else if (i == 2) {
                acct.setStatus(AccountStatus.INACTIVE);
                acct = accountRepository.saveAndFlush(acct);
            }
            extraAccounts.add(acct);
        }

        // Default admin accounts pagination: size 10, deterministic sort, summary totals
        mockMvc.perform(get("/api/admin/accounts/paged")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.content.length()").value(10))
                .andExpect(jsonPath("$.first").value(true));

        // Scoped search + status filter + sorting + page size=1
        mockMvc.perform(get("/api/admin/accounts/paged")
                        .param("search", uniqueTag)
                        .param("status", "FROZEN")
                        .param("sortBy", "balance")
                        .param("sortDir", "DESC")
                        .param("size", "1")
                        .param("page", "0")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].status").value("FROZEN"))
                .andExpect(jsonPath("$.content[0].balance").value(1100.00));

        // Search by prefixed ACC-<id>
        Account targetAccount = extraAccounts.get(5);
        mockMvc.perform(get("/api/admin/accounts/paged")
                        .param("search", "ACC-" + targetAccount.getAccountId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].accountNumber")
                        .value(targetAccount.getAccountNumber()));

        // Empty search & out-of-range page on accounts
        mockMvc.perform(get("/api/admin/accounts/paged")
                        .param("search", "NONEXISTENT-" + uniqueTag)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/api/admin/accounts/paged")
                        .param("search", uniqueTag)
                        .param("page", "99")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/api/admin/accounts/summary")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAccounts").value(
                        org.hamcrest.Matchers.greaterThanOrEqualTo(13)))
                .andExpect(jsonPath("$.frozenAccounts").value(
                        org.hamcrest.Matchers.greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.inactiveAccounts").value(
                        org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        // 3. Create 14 transactions (12 SUCCESS, 1 REJECTED, 1 FAILED) for Alice
        for (int i = 0; i < 6; i++) {
            mockMvc.perform(post("/api/customer/transactions/deposit")
                            .header("Authorization", "Bearer " + customerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "accountId": %d,
                                      "idempotencyKey": "ADM-DEP-%d-%s",
                                      "amount": 100.00
                                    }
                                    """.formatted(
                                    customerAccountId, i, UUID.randomUUID())))
                    .andExpect(status().isCreated());
            mockMvc.perform(post("/api/customer/transactions/withdraw")
                            .header("Authorization", "Bearer " + customerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "accountId": %d,
                                      "idempotencyKey": "ADM-WD-%d-%s",
                                      "amount": 25.00
                                    }
                                    """.formatted(
                                    customerAccountId, i, UUID.randomUUID())))
                    .andExpect(status().isCreated());
        }

        // Trigger REJECTED transaction
        mockMvc.perform(post("/api/customer/transactions/withdraw")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": %d,
                                  "idempotencyKey": "ADM-REJ-%s",
                                  "amount": 999999.00
                                }
                                """.formatted(
                                customerAccountId, UUID.randomUUID())))
                .andExpect(status().isBadRequest());

        // Persist a FAILED transaction linked to Alice's account
        String failedRef = "ADMFAIL-" + uniqueTag;
        jdbcTemplate.update(
                """
                INSERT INTO transactions
                    (transaction_reference, idempotency_key, from_account_id,
                     to_account_id, transaction_type, amount, status, failure_reason)
                VALUES (?, ?, ?, NULL, 'WITHDRAWAL', 50.00, 'FAILED', 'Simulated admin visibility failure')
                """,
                failedRef,
                "ADM-FAIL-IDEM-" + UUID.randomUUID(),
                customerAccountId);

        // Default Admin Transactions pagination: size 10, created_at DESC, transaction_id DESC
        String txPage0Json = mockMvc.perform(get("/api/admin/transactions/paged")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.content.length()").value(10))
                .andExpect(jsonPath("$.first").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String txPage1Json = mockMvc.perform(get("/api/admin/transactions/paged")
                        .param("page", "1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.first").value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();

        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var tx0 = mapper.readTree(txPage0Json).get("content");
        var tx1 = mapper.readTree(txPage1Json).get("content");
        List<Long> txIds = new ArrayList<>();
        tx0.forEach(n -> txIds.add(n.get("transactionId").asLong()));
        tx1.forEach(n -> txIds.add(n.get("transactionId").asLong()));
        assertEquals(txIds.size(), txIds.stream().distinct().count());
        for (int i = 1; i < txIds.size(); i++) {
            assertEquals(true, txIds.get(i - 1) > txIds.get(i),
                    "Expected deterministic descending transactionId ordering across pages");
        }

        // Filter FAILED with search by reference -> verifies failureReason & account numbers
        mockMvc.perform(get("/api/admin/transactions/paged")
                        .param("status", "FAILED")
                        .param("search", failedRef)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].status").value("FAILED"))
                .andExpect(jsonPath("$.content[0].failureReason")
                        .value("Simulated admin visibility failure"))
                .andExpect(jsonPath("$.content[0].fromAccountNumber").isNotEmpty());

        // Filter REJECTED -> verifies REJECTED reason visible to admin
        mockMvc.perform(get("/api/admin/transactions/paged")
                        .param("status", "REJECTED")
                        .param("type", "WITHDRAWAL")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(
                        org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.content[0].failureReason",
                        containsString("Insufficient balance")));

        // Out-of-range page and empty search on transactions
        mockMvc.perform(get("/api/admin/transactions/paged")
                        .param("page", "999")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/api/admin/transactions/paged")
                        .param("search", "NO-SUCH-TXN-" + uniqueTag)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/api/admin/transactions/summary")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTransactions").value(
                        org.hamcrest.Matchers.greaterThanOrEqualTo(14)))
                .andExpect(jsonPath("$.successfulTransactions").value(
                        org.hamcrest.Matchers.greaterThanOrEqualTo(12)))
                .andExpect(jsonPath("$.failedTransactions").value(
                        org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.rejectedTransactions").value(
                        org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        // Legacy bounded compatibility endpoints remain functional as JSON arrays
        mockMvc.perform(get("/api/admin/accounts")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
        mockMvc.perform(get("/api/admin/transactions")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    private Customer createCustomer(String firstName, String lastName) {
        Customer customer = new Customer();
        customer.setFirstName(firstName);
        customer.setLastName(lastName);
        customer.setEmail(UUID.randomUUID() + "@test.com");
        customer.setPhone("9876543210");
        customer.setStatus(CustomerStatus.ACTIVE);
        customer = customerRepository.saveAndFlush(customer);
        createdCustomerIds.add(customer.getCustomerId());
        return customer;
    }

    private User createUser(String email, UserRole role, Customer customer) {
        User user = new User();
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode("StrongPass123!"));
        user.setRole(role);
        user.setCustomer(customer);
        user.setEnabled(true);
        user = userRepository.saveAndFlush(user);
        createdUserIds.add(user.getUserId());
        return user;
    }

    private Account createAccount(Customer customer, BigDecimal balance) {
        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(
                "S" + UUID.randomUUID().toString().replace("-", "")
                        .substring(0, 12));
        account.setAccountType(AccountType.SAVINGS);
        account.setBalance(balance);
        account.setStatus(AccountStatus.ACTIVE);
        return accountRepository.saveAndFlush(account);
    }

    private UserDetails asUserDetails(User user) {
        return org.springframework.security.core.userdetails.User
                .withUsername(user.getEmail())
                .password(user.getPassword())
                .roles(user.getRole().name())
                .disabled(!user.isEnabled())
                .build();
    }
}
