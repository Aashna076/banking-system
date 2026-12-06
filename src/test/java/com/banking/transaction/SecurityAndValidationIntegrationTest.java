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

        mockMvc.perform(post("/api/simulation/run")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/customer/dashboard")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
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
