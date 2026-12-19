package com.banking.transaction;

import com.banking.transaction.config.TestDatabaseSafetyInitializer;
import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.CustomerStatus;
import com.banking.transaction.entity.User;
import com.banking.transaction.entity.UserRole;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.CustomerRepository;
import com.banking.transaction.repository.UserRepository;
import com.banking.transaction.service.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ContextConfiguration(initializers = TestDatabaseSafetyInitializer.class)
class AdminReportIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockMvc mockMvc;
    private String adminToken;
    private String customerToken;
    private final List<Long> createdCustomerIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
        createdCustomerIds.clear();
        createdUserIds.clear();

        String adminEmail = "rep-admin-" + UUID.randomUUID() + "@test.com";
        User adminUser = createUser(adminEmail, UserRole.ADMIN, null);
        adminToken = jwtService.generateToken(asUserDetails(adminUser));

        Customer authCustomer = createCustomer("Auth", "Customer");
        User customerUser = createUser(
                authCustomer.getEmail(), UserRole.CUSTOMER, authCustomer);
        customerToken = jwtService.generateToken(asUserDetails(customerUser));
    }

    @AfterEach
    void cleanUp() {
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE user_id = ?", userId);
        }
        for (Long customerId : createdCustomerIds) {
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
                    customerId, customerId);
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
                    customerId, customerId);
            jdbcTemplate.update(
                    """
                    DELETE FROM transactions
                    WHERE from_account_id IN (
                        SELECT account_id FROM accounts WHERE customer_id = ?
                    ) OR to_account_id IN (
                        SELECT account_id FROM accounts WHERE customer_id = ?
                    )
                    """,
                    customerId, customerId);
            jdbcTemplate.update("DELETE FROM accounts WHERE customer_id = ?", customerId);
            jdbcTemplate.update("DELETE FROM customers WHERE customer_id = ?", customerId);
        }
    }

    @Test
    void reportEndpointsRequireAdminRoleAndRejectCustomersWith403() throws Exception {
        mockMvc.perform(get("/api/admin/reports/top-accounts"))
                .andExpect(status().isUnauthorized());

        String[] endpoints = {
                "/api/admin/reports/top-accounts",
                "/api/admin/reports/failed-transactions",
                "/api/admin/reports/daily-transaction-summary",
                "/api/admin/reports/accounts-above-threshold",
                "/api/admin/reports/customers/search"
        };
        for (String endpoint : endpoints) {
            mockMvc.perform(get(endpoint)
                            .header("Authorization", "Bearer " + customerToken))
                    .andExpect(status().isForbidden());
        }

        mockMvc.perform(get("/api/admin/reports/customers/1/transactions")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void topAccountsAndThresholdReportsPreventSelfTransferAndAuditDoubleCounting()
            throws Exception {
        Customer owner = createCustomer("Volume", "Owner");
        List<Account> accounts = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            accounts.add(createAccount(owner, AccountType.SAVINGS, "5000.00"));
        }

        // Account 0 gets 5 distinct settled transactions (including 1 self-transfer,
        // which must count as 1, plus 2 audit rows, which must not multiply the count),
        // plus 1 REJECTED withdrawal (excluded from Report 1 SUCCESS volume, included in Report 4).
        Account topAccount = accounts.get(0);
        Account partnerAccount = accounts.get(1);

        insertTx(null, topAccount.getAccountId(), "DEPOSIT", "100.00", "SUCCESS", null,
                LocalDateTime.of(2026, 12, 11, 9, 0), 2);
        Long selfTransferId = insertTx(topAccount.getAccountId(), topAccount.getAccountId(),
                "TRANSFER", "50.00", "SUCCESS", null,
                LocalDateTime.of(2026, 12, 11, 9, 5), 2);
        // Distinct-account transfer counts once for topAccount and once for partnerAccount
        insertTx(topAccount.getAccountId(), partnerAccount.getAccountId(),
                "TRANSFER", "75.00", "SUCCESS", null,
                LocalDateTime.of(2026, 12, 11, 9, 10), 2);
        insertTx(topAccount.getAccountId(), null, "WITHDRAWAL", "25.00", "SUCCESS", null,
                LocalDateTime.of(2026, 12, 11, 9, 15), 1);
        insertTx(null, topAccount.getAccountId(), "DEPOSIT", "40.00", "SUCCESS", null,
                LocalDateTime.of(2026, 12, 11, 9, 20), 1);
        insertTx(topAccount.getAccountId(), null, "WITHDRAWAL", "999.00", "REJECTED",
                "Account is frozen", LocalDateTime.of(2026, 12, 11, 9, 25), 1);

        // Give partnerAccount 3 more deposits so partnerAccount has 4 total SUCCESS rows
        for (int i = 0; i < 3; i++) {
            insertTx(null, partnerAccount.getAccountId(), "DEPOSIT", "10.00", "SUCCESS", null,
                    LocalDateTime.of(2026, 12, 11, 10, i), 1);
        }

        // Give accounts 2..10 strictly 1, 2, ... transactions (account 10 has 2 rows = threshold test)
        for (int idx = 2; idx < 11; idx++) {
            int count = (idx == 2) ? 3 : 2;
            for (int c = 0; c < count; c++) {
                insertTx(null, accounts.get(idx).getAccountId(), "DEPOSIT", "20.00",
                        "SUCCESS", null, LocalDateTime.of(2026, 12, 11, 11, c), 1);
            }
        }

        // Report 1: caps at 10, ranks topAccount (#1, count=5, amount=290.00) above partnerAccount (#2, count=4)
        mockMvc.perform(get("/api/admin/reports/top-accounts")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)))
                .andExpect(jsonPath("$[0].rank").value(1))
                .andExpect(jsonPath("$[0].accountNumber").value(topAccount.getAccountNumber()))
                .andExpect(jsonPath("$[0].transactionCount").value(5))
                .andExpect(jsonPath("$[0].totalAmount").value(290.0))
                .andExpect(jsonPath("$[1].accountNumber").value(partnerAccount.getAccountNumber()))
                .andExpect(jsonPath("$[1].transactionCount").value(4));

        // Report 1 invalid limit -> 400
        mockMvc.perform(get("/api/admin/reports/top-accounts")
                        .param("limit", "0")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        // Report 4: minTransactions=3 includes topAccount (6 total rows: 5 SUCCESS + 1 REJECTED)
        // and partnerAccount (4), and excludes account 2 which has == 3 transactions!
        // Verify multi-page navigation (size=1 -> totalElements=2, totalPages=2, page 0, page 1, out-of-range page 2)
        mockMvc.perform(get("/api/admin/reports/accounts-above-threshold")
                        .param("minTransactions", "3")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].accountNumber").value(topAccount.getAccountNumber()))
                .andExpect(jsonPath("$.content[0].transactionCount").value(6))
                .andExpect(jsonPath("$.content[1].accountNumber").value(partnerAccount.getAccountNumber()))
                .andExpect(jsonPath("$.content[1].transactionCount").value(4))
                .andExpect(jsonPath("$.content[*].accountNumber",
                        not(hasItem(accounts.get(2).getAccountNumber()))));

        mockMvc.perform(get("/api/admin/reports/accounts-above-threshold")
                        .param("minTransactions", "3")
                        .param("page", "0")
                        .param("size", "1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].accountNumber").value(topAccount.getAccountNumber()));

        mockMvc.perform(get("/api/admin/reports/accounts-above-threshold")
                        .param("minTransactions", "3")
                        .param("page", "1")
                        .param("size", "1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].accountNumber").value(partnerAccount.getAccountNumber()));

        mockMvc.perform(get("/api/admin/reports/accounts-above-threshold")
                        .param("minTransactions", "3")
                        .param("page", "5")
                        .param("size", "1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content", hasSize(0)));

        // Report 4 multi-page across accounts > 1 (all 11 accounts -> 3 pages at size=4: 4, 4, 3)
        mockMvc.perform(get("/api/admin/reports/accounts-above-threshold")
                        .param("minTransactions", "1")
                        .param("page", "1")
                        .param("size", "4")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.content", hasSize(4)));

        // Report 4 empty result and parameter validation
        mockMvc.perform(get("/api/admin/reports/accounts-above-threshold")
                        .param("minTransactions", "100")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.content", hasSize(0)));

        mockMvc.perform(get("/api/admin/reports/accounts-above-threshold")
                        .param("minTransactions", "-1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/admin/reports/accounts-above-threshold")
                        .param("page", "-1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/admin/reports/accounts-above-threshold")
                        .param("size", "101")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        // Silence unused variable warning while ensuring self-transfer created 2 audit rows
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transaction_audit_logs WHERE transaction_id = ?",
                Integer.class, selfTransferId));
    }

    @Test
    void failedAndDailyReportsGroupAccuratelyPaginateAndValidateParameters() throws Exception {
        Customer owner = createCustomer("Report", "Tester");
        Account accountA = createAccount(owner, AccountType.SAVINGS, "5000.00");
        Account accountB = createAccount(owner, AccountType.CURRENT, "5000.00");

        // Report 2 fixtures: 5 distinct grouped failure buckets across 6 underlying transactions:
        // Group 1: FAILED / PROCESSING_ERROR / Database timeout (2 rows, sum 350.00)
        // Group 2: FAILED / INSUFFICIENT_BALANCE / Balance low (1 row, 200.00)
        // Group 3: FAILED / ACCOUNT_NOT_FOUND / Missing dest (1 row, 120.00)
        // Group 4: REJECTED / BUSINESS_REJECTION / Account is frozen (1 row, 75.00)
        // Group 5: REJECTED / BUSINESS_REJECTION / Unspecified reason (1 row, 50.00)
        Long fail1 = insertTx(accountA.getAccountId(), null, "WITHDRAWAL", "100.00",
                "FAILED", "Database timeout", LocalDateTime.of(2026, 12, 8, 12, 0), 2);
        Long fail2 = insertTx(accountA.getAccountId(), null, "WITHDRAWAL", "250.00",
                "FAILED", "Database timeout", LocalDateTime.of(2026, 12, 8, 13, 0), 2);
        Long fail3 = insertTx(accountA.getAccountId(), null, "WITHDRAWAL", "200.00",
                "FAILED", "Balance low", LocalDateTime.of(2026, 12, 8, 13, 15), 1);
        Long fail4 = insertTx(accountA.getAccountId(), null, "TRANSFER", "120.00",
                "FAILED", "Missing dest", LocalDateTime.of(2026, 12, 8, 13, 30), 1);
        insertFailedRow(fail1, "PROCESSING_ERROR", "Database timeout");
        insertFailedRow(fail2, "PROCESSING_ERROR", "Database timeout");
        insertFailedRow(fail3, "INSUFFICIENT_BALANCE", "Balance low");
        insertFailedRow(fail4, "ACCOUNT_NOT_FOUND", "Missing dest");

        insertTx(accountA.getAccountId(), null, "WITHDRAWAL", "75.00",
                "REJECTED", "Account is frozen", LocalDateTime.of(2026, 12, 8, 14, 0), 1);
        insertTx(accountA.getAccountId(), null, "DEPOSIT", "50.00",
                "REJECTED", "   ", LocalDateTime.of(2026, 12, 8, 15, 0), 1);

        // Report 3 fixtures: 5 distinct (date, type) groups across 7 settled transactions
        insertTx(null, accountA.getAccountId(), "DEPOSIT", "100.00",
                "SUCCESS", null, LocalDateTime.of(2026, 12, 7, 9, 0), 1);
        insertTx(accountA.getAccountId(), null, "WITHDRAWAL", "40.00",
                "SUCCESS", null, LocalDateTime.of(2026, 12, 8, 9, 0), 1);
        insertTx(null, accountA.getAccountId(), "DEPOSIT", "400.00",
                "SUCCESS", null, LocalDateTime.of(2026, 12, 9, 10, 0), 1);
        insertTx(null, accountB.getAccountId(), "DEPOSIT", "50.00",
                "SUCCESS", null, LocalDateTime.of(2026, 12, 10, 10, 0), 1);
        insertTx(accountA.getAccountId(), accountB.getAccountId(), "TRANSFER", "150.00",
                "SUCCESS", null, LocalDateTime.of(2026, 12, 10, 11, 30), 2);
        insertTx(accountA.getAccountId(), accountB.getAccountId(), "TRANSFER", "50.00",
                "SUCCESS", null, LocalDateTime.of(2026, 12, 10, 16, 45), 2);
        insertTx(accountA.getAccountId(), null, "WITHDRAWAL", "30.00",
                "SUCCESS", null, LocalDateTime.of(2026, 12, 10, 17, 0), 1);

        // Report 2 checks: totalElements == 5 grouped buckets (not 6 transactions!),
        // multi-page first/middle/last/out-of-range at size=2
        mockMvc.perform(get("/api/admin/reports/failed-transactions")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content[0].failureReason").value("Database timeout"))
                .andExpect(jsonPath("$.content[0].transactionCount").value(2))
                .andExpect(jsonPath("$.content[0].totalAmount").value(350.0))
                .andExpect(jsonPath("$.content[?(@.failureReason=='Account is frozen' && @.status=='REJECTED')].transactionCount")
                        .value(hasItem(1)))
                .andExpect(jsonPath("$.content[?(@.failureReason=='Unspecified reason' && @.status=='REJECTED')].transactionCount")
                        .value(hasItem(1)));

        mockMvc.perform(get("/api/admin/reports/failed-transactions")
                        .param("page", "0")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].failureReason").value("Database timeout"))
                .andExpect(jsonPath("$.content[1].failureReason").value("Balance low"));

        mockMvc.perform(get("/api/admin/reports/failed-transactions")
                        .param("page", "1")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].failureReason").value("Missing dest"))
                .andExpect(jsonPath("$.content[1].failureReason").value("Account is frozen"));

        mockMvc.perform(get("/api/admin/reports/failed-transactions")
                        .param("page", "2")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].failureReason").value("Unspecified reason"));

        mockMvc.perform(get("/api/admin/reports/failed-transactions")
                        .param("page", "5")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.content", hasSize(0)));

        mockMvc.perform(get("/api/admin/reports/failed-transactions")
                        .param("size", "0")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        // Report 3 checks: totalElements == 6 (date, type) groups across pages 0, 1, 2 at size=2,
        // descending dates, transfer not doubled (150 + 50 = 200), type filter preservation across pages
        mockMvc.perform(get("/api/admin/reports/daily-transaction-summary")
                        .param("startDate", "2026-12-07")
                        .param("endDate", "2026-12-10")
                        .param("page", "0")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(6))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].transactionDate").value("2026-12-10"))
                .andExpect(jsonPath("$.content[0].transactionType").value("DEPOSIT"))
                .andExpect(jsonPath("$.content[1].transactionDate").value("2026-12-10"))
                .andExpect(jsonPath("$.content[1].transactionType").value("TRANSFER"))
                .andExpect(jsonPath("$.content[1].transactionCount").value(2))
                .andExpect(jsonPath("$.content[1].totalAmount").value(200.0));

        mockMvc.perform(get("/api/admin/reports/daily-transaction-summary")
                        .param("startDate", "2026-12-07")
                        .param("endDate", "2026-12-10")
                        .param("page", "1")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].transactionDate").value("2026-12-10"))
                .andExpect(jsonPath("$.content[0].transactionType").value("WITHDRAWAL"))
                .andExpect(jsonPath("$.content[1].transactionDate").value("2026-12-09"))
                .andExpect(jsonPath("$.content[1].transactionType").value("DEPOSIT"));

        mockMvc.perform(get("/api/admin/reports/daily-transaction-summary")
                        .param("startDate", "2026-12-07")
                        .param("endDate", "2026-12-10")
                        .param("page", "2")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].transactionDate").value("2026-12-08"))
                .andExpect(jsonPath("$.content[1].transactionDate").value("2026-12-07"));

        // Preserve type filter across paginated pages (3 DEPOSIT dates at size=2 -> 2 on page 0, 1 on page 1)
        mockMvc.perform(get("/api/admin/reports/daily-transaction-summary")
                        .param("startDate", "2026-12-07")
                        .param("endDate", "2026-12-10")
                        .param("type", "DEPOSIT")
                        .param("page", "1")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].transactionDate").value("2026-12-07"))
                .andExpect(jsonPath("$.content[0].transactionType").value("DEPOSIT"));

        mockMvc.perform(get("/api/admin/reports/daily-transaction-summary")
                        .param("startDate", "2020-01-01")
                        .param("endDate", "2020-01-10")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.content", hasSize(0)));

        mockMvc.perform(get("/api/admin/reports/daily-transaction-summary")
                        .param("startDate", "2026-12-10")
                        .param("endDate", "2026-12-09")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/admin/reports/daily-transaction-summary")
                        .param("page", "-1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void customerHistoryReportSearchesSafelyPaginatesAndPreservesVisibilityRules()
            throws Exception {
        Customer recipient = createCustomer("Recipient", "Alpha");
        Customer sender = createCustomer("Sender", "Beta");
        Account recipientAcc = createAccount(recipient, AccountType.SAVINGS, "5000.00");
        Account senderAcc = createAccount(sender, AccountType.SAVINGS, "5000.00");

        LocalDateTime sameTime = LocalDateTime.of(2026, 12, 12, 10, 0);
        // 11 visible transactions on recipientAcc + 1 hidden incoming REJECTED transfer from senderAcc
        for (int i = 0; i < 10; i++) {
            insertTx(null, recipientAcc.getAccountId(), "DEPOSIT", "10.00",
                    "SUCCESS", null, sameTime, 1);
        }
        insertTx(senderAcc.getAccountId(), recipientAcc.getAccountId(), "TRANSFER", "25.00",
                "SUCCESS", null, sameTime, 2);
        Long hiddenIncomingId = insertTx(
                senderAcc.getAccountId(), recipientAcc.getAccountId(), "TRANSFER", "999.00",
                "REJECTED", "Account is frozen", sameTime, 2);

        // Customer search matches CUS-<id> without exposing phone or passwordHash
        mockMvc.perform(get("/api/admin/reports/customers/search")
                        .param("query", "CUS-" + recipient.getCustomerId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].customerId").value(recipient.getCustomerId()))
                .andExpect(jsonPath("$[0].accountCount").value(1))
                .andExpect(jsonPath("$[0].phone").doesNotExist())
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());

        // Report 5 page 0 (size 10) & page 1 (1 remaining row): totalElements == 11 (excludes hidden incoming rejection)
        mockMvc.perform(get("/api/admin/reports/customers/{id}/transactions",
                        recipient.getCustomerId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.content", hasSize(10)))
                .andExpect(jsonPath("$.content[*].transactionId",
                        not(hasItem(hiddenIncomingId.intValue()))));

        mockMvc.perform(get("/api/admin/reports/customers/{id}/transactions",
                        recipient.getCustomerId())
                        .param("page", "1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.totalElements").value(11));

        // Sender STILL sees the rejected outgoing transfer in Report 5
        mockMvc.perform(get("/api/admin/reports/customers/{id}/transactions",
                        sender.getCustomerId())
                        .param("status", "REJECTED")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", greaterThan(0)))
                .andExpect(jsonPath("$.content[0].failureReason",
                        containsString("Account is frozen")));

        // Unknown customer returns 404; invalid page returns 400
        mockMvc.perform(get("/api/admin/reports/customers/999999999/transactions")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/admin/reports/customers/{id}/transactions",
                        recipient.getCustomerId())
                        .param("page", "-1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void dailySummaryDec4BoundariesAndCustomerSearchIsolation() throws Exception {
        Customer aashna = createCustomer("Aashna", "Garg");
        aashna.setEmail("aashna-" + UUID.randomUUID() + "@test.com");
        customerRepository.saveAndFlush(aashna);

        Customer yashika = createCustomer("Yashika", "Dhanda");
        yashika.setEmail("yashika-" + UUID.randomUUID() + "@test.com");
        customerRepository.saveAndFlush(yashika);

        Account aashnaAccount = createAccount(aashna, AccountType.SAVINGS, "5000.00");

        // Outside lower bound, inside Dec 4 (midday + 23:59:59), Dec 4 REJECTED, and outside upper bound
        insertTx(null, aashnaAccount.getAccountId(), "DEPOSIT", "100.00",
                "SUCCESS", null, LocalDateTime.of(2026, 11, 30, 23, 59, 59), 1);
        insertTx(null, aashnaAccount.getAccountId(), "DEPOSIT", "2000.00",
                "SUCCESS", null, LocalDateTime.of(2026, 12, 4, 14, 0, 32), 1);
        insertTx(aashnaAccount.getAccountId(), null, "WITHDRAWAL", "500.00",
                "SUCCESS", null, LocalDateTime.of(2026, 12, 4, 23, 59, 59), 1);
        insertTx(aashnaAccount.getAccountId(), null, "WITHDRAWAL", "300.00",
                "REJECTED", "Account is frozen", LocalDateTime.of(2026, 12, 4, 16, 0, 0), 1);
        insertTx(null, aashnaAccount.getAccountId(), "DEPOSIT", "999.00",
                "SUCCESS", null, LocalDateTime.of(2026, 12, 5, 0, 0, 0), 1);

        // Daily summary across 2026-12-01..2026-12-04 includes both Dec 4 SUCCESS entries only
        mockMvc.perform(get("/api/admin/reports/daily-transaction-summary")
                        .param("startDate", "2026-12-01")
                        .param("endDate", "2026-12-04")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].transactionDate").value("2026-12-04"))
                .andExpect(jsonPath("$.content[0].transactionType").value("DEPOSIT"))
                .andExpect(jsonPath("$.content[0].transactionCount").value(1))
                .andExpect(jsonPath("$.content[0].totalAmount").value(2000.0))
                .andExpect(jsonPath("$.content[1].transactionDate").value("2026-12-04"))
                .andExpect(jsonPath("$.content[1].transactionType").value("WITHDRAWAL"))
                .andExpect(jsonPath("$.content[1].transactionCount").value(1))
                .andExpect(jsonPath("$.content[1].totalAmount").value(500.0));

        // Report 2 includes the Dec 4 REJECTED attempt
        mockMvc.perform(get("/api/admin/reports/failed-transactions")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.status=='REJECTED' && @.failureReason=='Account is frozen')].transactionCount")
                        .value(hasItem(1)));

        // Customer search isolation: Yashika then Aashna, plus CUS-<id>, numeric ID, and email
        mockMvc.perform(get("/api/admin/reports/customers/search")
                        .param("query", "Yashika")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].customerId").value(yashika.getCustomerId()));

        mockMvc.perform(get("/api/admin/reports/customers/search")
                        .param("query", "Aashna")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].customerId").value(aashna.getCustomerId()));

        mockMvc.perform(get("/api/admin/reports/customers/search")
                        .param("query", "CUS-" + aashna.getCustomerId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].customerId").value(aashna.getCustomerId()));

        mockMvc.perform(get("/api/admin/reports/customers/search")
                        .param("query", String.valueOf(yashika.getCustomerId()))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].customerId").value(yashika.getCustomerId()));

        mockMvc.perform(get("/api/admin/reports/customers/search")
                        .param("query", aashna.getEmail())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].customerId").value(aashna.getCustomerId()));
    }

    private Customer createCustomer(String firstName, String lastName) {
        Customer customer = new Customer();
        customer.setFirstName(firstName);
        customer.setLastName(lastName);
        customer.setEmail(UUID.randomUUID() + "@test.com");
        customer.setPhone("9999999991");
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

    private Account createAccount(Customer customer, AccountType type, String balance) {
        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(
                "R" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        account.setAccountType(type);
        account.setBalance(new BigDecimal(balance));
        account.setStatus(AccountStatus.ACTIVE);
        return accountRepository.saveAndFlush(account);
    }

    private Long insertTx(
            Long fromAccountId,
            Long toAccountId,
            String type,
            String amount,
            String status,
            String failureReason,
            LocalDateTime createdAt,
            int auditRowCount) {
        String ref = "REP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        String idem = "REP-IDEM-" + UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO transactions
                    (transaction_reference, idempotency_key, from_account_id,
                     to_account_id, transaction_type, amount, status,
                     failure_reason, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                ref,
                idem,
                fromAccountId,
                toAccountId,
                type,
                new BigDecimal(amount),
                status,
                failureReason,
                Timestamp.valueOf(createdAt));
        Long txId = jdbcTemplate.queryForObject(
                "SELECT transaction_id FROM transactions WHERE transaction_reference = ?",
                Long.class,
                ref);
        String auditResult = "SUCCESS".equals(status) ? "SUCCESS"
                : "REJECTED".equals(status) ? "REJECTED" : "FAILED";
        Long primaryAuditAccount = fromAccountId != null ? fromAccountId : toAccountId;
        for (int i = 0; i < auditRowCount; i++) {
            jdbcTemplate.update(
                    """
                    INSERT INTO transaction_audit_logs
                        (transaction_id, account_id, action, result, reason, thread_name, duration_ms)
                    VALUES (?, ?, ?, ?, ?, 'test-worker', 5)
                    """,
                    txId,
                    primaryAuditAccount,
                    type,
                    auditResult,
                    failureReason);
        }
        return txId;
    }

    private void insertFailedRow(Long transactionId, String errorCategory, String reason) {
        jdbcTemplate.update(
                """
                INSERT INTO failed_transactions (transaction_id, error_category, reason)
                VALUES (?, ?, ?)
                """,
                transactionId,
                errorCategory,
                reason);
    }

    private UserDetails asUserDetails(User user) {
        return org.springframework.security.core.userdetails.User.builder()
                .username(user.getEmail())
                .password(user.getPassword())
                .authorities("ROLE_" + user.getRole().name())
                .build();
    }

    private static void assertEquals(int expected, Integer actual) {
        org.junit.jupiter.api.Assertions.assertEquals(expected, actual);
    }
}
