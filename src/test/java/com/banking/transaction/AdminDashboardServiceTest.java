package com.banking.transaction;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.exception.InvalidTransactionException;
import com.banking.transaction.repository.AccountApplicationRepository;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.CustomerRepository;
import com.banking.transaction.repository.TransactionRepository;
import com.banking.transaction.service.AdminDashboardService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminDashboardServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private AccountApplicationRepository applicationRepository;

    @InjectMocks
    private AdminDashboardService dashboardService;

    @Test
    void dashboardCountsAllApplicationAndTransactionStatusesUsingGroupedQueries() {
        when(customerRepository.count()).thenReturn(1L);
        when(accountRepository.count()).thenReturn(2L);
        when(applicationRepository.countGroupedByStatus()).thenReturn(List.of(
                new Object[]{AccountApplicationStatus.APPROVED, 2L},
                new Object[]{AccountApplicationStatus.REJECTED, 1L}));
        when(transactionRepository.countGroupedByStatus()).thenReturn(List.of(
                new Object[]{TransactionStatus.PENDING, 2L},
                new Object[]{TransactionStatus.SUCCESS, 3L},
                new Object[]{TransactionStatus.FAILED, 4L},
                new Object[]{TransactionStatus.REJECTED, 1L}));

        var dashboard = dashboardService.getDashboard();

        assertEquals(0L, dashboard.pendingApplications());
        assertEquals(2L, dashboard.approvedApplications());
        assertEquals(1L, dashboard.rejectedApplications());
        assertEquals(10L, dashboard.totalTransactions());
        assertEquals(3L, dashboard.successfulTransactions());
        assertEquals(4L, dashboard.failedTransactions());
        assertEquals(2L, dashboard.pendingTransactions());
        assertEquals(1L, dashboard.rejectedTransactions());

        verify(applicationRepository).countGroupedByStatus();
        verify(transactionRepository).countGroupedByStatus();
        verify(transactionRepository, never()).countByStatus(any());
        verify(applicationRepository, never()).countByStatus(any());
    }

    @Test
    // Deliberately regression-tests the @Deprecated(since = "phase-3") compatibility wrapper.
    @SuppressWarnings("deprecation")
    void legacyTransactionsEndpointUsesBoundedPrefetchedQueryInsteadOfUnboundedFindAll() {
        when(transactionRepository.findRecentWithDetails(PageRequest.of(0, 100)))
                .thenReturn(List.of());

        assertEquals(List.of(), dashboardService.getTransactions());

        verify(transactionRepository).findRecentWithDetails(PageRequest.of(0, 100));
        verify(transactionRepository, never()).findAll();
    }

    @Test
    // Deliberately regression-tests the @Deprecated(since = "phase-3") compatibility wrapper.
    @SuppressWarnings("deprecation")
    void legacyAccountsEndpointUsesBoundedPrefetchedQuery() {
        when(accountRepository.findRecentWithCustomer(any(Pageable.class)))
                .thenReturn(List.of());

        assertEquals(List.of(), dashboardService.getAccounts());

        verify(accountRepository).findRecentWithCustomer(any(Pageable.class));
        verify(accountRepository, never()).findAll();
    }

    @Test
    void accountsPagedNormalizesPrefixedIdsAndFiltersAtDatabaseLevel() {
        Customer owner = new Customer();
        owner.setCustomerId(5L);
        owner.setFirstName("Ada");
        owner.setLastName("Lovelace");

        Account account = new Account();
        account.setAccountId(42L);
        account.setAccountNumber("S00042");
        account.setAccountType(AccountType.SAVINGS);
        account.setStatus(AccountStatus.FROZEN);
        account.setBalance(new BigDecimal("1200.50"));
        account.setCustomer(owner);

        Pageable pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt"));
        when(accountRepository.findAdminAccounts(
                AccountStatus.FROZEN, "acc-42", 42L, pageable))
                .thenReturn(new PageImpl<>(List.of(account), pageable, 1));

        var page = dashboardService.getAccountsPaged(
                pageable, AccountStatus.FROZEN, " ACC-42 ");

        assertEquals(1, page.getTotalElements());
        assertEquals("Ada Lovelace", page.getContent().get(0).customerName());
        assertEquals("FROZEN", page.getContent().get(0).status());
        verify(accountRepository).findAdminAccounts(
                AccountStatus.FROZEN, "acc-42", 42L, pageable);
    }

    @Test
    void accountsSummaryAggregatesAllStatusesAndTotalBalance() {
        when(accountRepository.summarizeByStatus()).thenReturn(List.of(
                new Object[]{AccountStatus.ACTIVE, 3L, new BigDecimal("5000.00")},
                new Object[]{AccountStatus.FROZEN, 1L, new BigDecimal("1500.25")},
                new Object[]{AccountStatus.INACTIVE, 2L, new BigDecimal("0.00")}));

        var summary = dashboardService.getAccountsSummary();

        assertEquals(6L, summary.totalAccounts());
        assertEquals(3L, summary.activeAccounts());
        assertEquals(1L, summary.frozenAccounts());
        assertEquals(2L, summary.inactiveAccounts());
        assertEquals(new BigDecimal("6500.25"), summary.totalBalance());
    }

    @Test
    void transactionsPagedParsesTxnIdAndPreservesFailureReason() {
        Customer owner = new Customer();
        owner.setCustomerId(5L);
        owner.setFirstName("Grace");
        owner.setLastName("Hopper");

        Account source = new Account();
        source.setAccountId(9L);
        source.setAccountNumber("BANK-9");
        source.setCustomer(owner);

        Transaction rejected = new Transaction();
        rejected.setTransactionId(77L);
        rejected.setTransactionReference("TXN-REJ-77");
        rejected.setTransactionType(TransactionType.WITHDRAWAL);
        rejected.setFromAccount(source);
        rejected.setAmount(new BigDecimal("999.00"));
        rejected.setStatus(TransactionStatus.REJECTED);
        rejected.setFailureReason("Account is frozen");

        Pageable pageable = PageRequest.of(0, 10);
        when(transactionRepository.findAdminTransactions(
                TransactionType.WITHDRAWAL, TransactionStatus.REJECTED,
                "txn-77", 77L, pageable))
                .thenReturn(new PageImpl<>(List.of(rejected), pageable, 1));

        var page = dashboardService.getTransactionsPaged(
                pageable, TransactionType.WITHDRAWAL, TransactionStatus.REJECTED,
                " TXN-77 ");

        assertEquals(1, page.getTotalElements());
        assertEquals("REJECTED", page.getContent().get(0).status());
        assertEquals("Account is frozen",
                page.getContent().get(0).failureReason());
    }

    @Test
    void overlongSearchQueryIsRejectedWithoutDatabaseQuery() {
        assertThrows(
                InvalidTransactionException.class,
                () -> dashboardService.getAccountsPaged(
                        PageRequest.of(0, 10), null, "a".repeat(51)));
        assertThrows(
                InvalidTransactionException.class,
                () -> dashboardService.getTransactionsPaged(
                        PageRequest.of(0, 10), null, null, "b".repeat(51)));

        verifyNoInteractions(accountRepository, transactionRepository);
    }

    @Test
    void customersUseGroupedAccountCountsWithoutPerCustomerQueries() {
        Customer customer = new Customer();
        customer.setCustomerId(11L);
        customer.setFirstName("Alan");
        customer.setLastName("Turing");
        customer.setEmail("alan@example.com");
        customer.setPhone("9999999999");

        when(customerRepository.findAll()).thenReturn(List.of(customer));
        when(accountRepository.countGroupedByCustomerId())
                .thenReturn(List.<Object[]>of(new Object[]{11L, 3L}));

        var result = dashboardService.getCustomers();

        assertEquals(1, result.size());
        assertEquals(3, result.get(0).accountCount());
        verify(accountRepository, never()).findByCustomerCustomerId(eq(11L));
    }
}
