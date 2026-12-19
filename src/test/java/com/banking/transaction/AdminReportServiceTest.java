package com.banking.transaction;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.CustomerStatus;
import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.exception.CustomerNotFoundException;
import com.banking.transaction.exception.InvalidTransactionException;
import com.banking.transaction.repository.CustomerRepository;
import com.banking.transaction.repository.TransactionRepository;
import com.banking.transaction.service.AdminReportService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminReportServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private CustomerRepository customerRepository;

    @InjectMocks
    private AdminReportService reportService;

    @Test
    void topAccountsAssignsDeterministicRanksAndCapsOversizedLimit() {
        when(transactionRepository.findTopAccountsByTransactionVolume(50))
                .thenReturn(List.of(
                        new Object[]{
                                8L, "S00008", "SAVINGS", "ACTIVE",
                                3L, "Ada Lovelace", 42L, new BigDecimal("12500.50")
                        },
                        new Object[]{
                                9L, "C00009", "CURRENT", "FROZEN",
                                4L, "Grace Hopper", 17L, new BigDecimal("4200.00")
                        }));

        var results = reportService.getTopAccounts(200);

        assertEquals(2, results.size());
        assertEquals(1, results.get(0).rank());
        assertEquals("S00008", results.get(0).accountNumber());
        assertEquals(42L, results.get(0).transactionCount());
        assertEquals(new BigDecimal("12500.50"), results.get(0).totalAmount());
        assertEquals("SUCCESS", results.get(0).statusScope());
        assertEquals(2, results.get(1).rank());
        assertEquals("FROZEN", results.get(1).accountStatus());
        verify(transactionRepository).findTopAccountsByTransactionVolume(50);
    }

    @Test
    void topAccountsRejectsNonPositiveLimit() {
        assertThrows(
                InvalidTransactionException.class,
                () -> reportService.getTopAccounts(0));
        verifyNoInteractions(transactionRepository);
    }

    @Test
    void failedTransactionsPaginatesGroupedStatusesAndShortCircuitsWhenEmpty() {
        when(transactionRepository.countFailedTransactionsGroupedByReason())
                .thenReturn(12L);
        when(transactionRepository.findFailedTransactionsGroupedByReasonPaged(2, 2L))
                .thenReturn(List.of(
                        new Object[]{
                                "FAILED", "INSUFFICIENT_BALANCE",
                                "Insufficient balance", 12L, new BigDecimal("9000.00")
                        },
                        new Object[]{
                                "REJECTED", "BUSINESS_REJECTION",
                                "Account is frozen", 2L, new BigDecimal("500.00")
                        }));

        var page = reportService.getFailedTransactionsReport(PageRequest.of(1, 2));

        assertEquals(12L, page.getTotalElements());
        assertEquals(6, page.getTotalPages());
        assertEquals(1, page.getNumber());
        assertEquals(2, page.getSize());
        assertEquals(false, page.isFirst());
        assertEquals(false, page.isLast());
        assertEquals(2, page.getContent().size());
        assertEquals("FAILED", page.getContent().get(0).status());
        assertEquals("Insufficient balance", page.getContent().get(0).failureReason());
        assertEquals("REJECTED", page.getContent().get(1).status());
        assertEquals("BUSINESS_REJECTION", page.getContent().get(1).errorCategory());

        when(transactionRepository.countFailedTransactionsGroupedByReason())
                .thenReturn(0L);
        var emptyPage = reportService.getFailedTransactionsReport(PageRequest.of(0, 10));
        assertEquals(0L, emptyPage.getTotalElements());
        assertEquals(0, emptyPage.getTotalPages());
        assertTrue(emptyPage.getContent().isEmpty());
    }

    @Test
    void dailySummaryConvertsDatesPaginatesAndValidatesRanges() {
        LocalDateTime start = LocalDate.of(2026, 12, 1).atStartOfDay();
        LocalDateTime endExclusive = LocalDate.of(2026, 12, 5).atStartOfDay();
        when(transactionRepository.countDailyTransactionSummary(
                start, endExclusive, "TRANSFER"))
                .thenReturn(5L);
        when(transactionRepository.findDailyTransactionSummaryPaged(
                start, endExclusive, "TRANSFER", 2, 4L))
                .thenReturn(List.<Object[]>of(new Object[]{
                        Date.valueOf("2026-12-01"), "TRANSFER",
                        15L, new BigDecimal("3500.75")
                }));

        var page = reportService.getDailyTransactionSummary(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 4),
                TransactionType.TRANSFER,
                PageRequest.of(2, 2));

        assertEquals(5L, page.getTotalElements());
        assertEquals(3, page.getTotalPages());
        assertEquals(true, page.isLast());
        assertEquals(1, page.getContent().size());
        assertEquals(LocalDate.of(2026, 12, 1), page.getContent().get(0).transactionDate());
        assertEquals("TRANSFER", page.getContent().get(0).transactionType());
        assertEquals(15L, page.getContent().get(0).transactionCount());
        assertEquals(new BigDecimal("3500.75"), page.getContent().get(0).totalAmount());

        // Out-of-range page preserves metadata without executing paged rows query
        var outOfRange = reportService.getDailyTransactionSummary(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 4),
                TransactionType.TRANSFER,
                PageRequest.of(4, 2));
        assertEquals(5L, outOfRange.getTotalElements());
        assertEquals(3, outOfRange.getTotalPages());
        assertTrue(outOfRange.getContent().isEmpty());

        assertThrows(
                InvalidTransactionException.class,
                () -> reportService.getDailyTransactionSummary(
                        LocalDate.of(2026, 12, 10),
                        LocalDate.of(2026, 12, 1),
                        null,
                        PageRequest.of(0, 10)));
        assertThrows(
                InvalidTransactionException.class,
                () -> reportService.getDailyTransactionSummary(
                        LocalDate.of(2024, 1, 1),
                        LocalDate.of(2026, 12, 1),
                        null,
                        PageRequest.of(0, 10)));
    }

    @Test
    void accountsAboveThresholdValidatesBoundsPaginatesAndMapsResults() {
        when(transactionRepository.countAccountsAboveTransactionThreshold(5L))
                .thenReturn(1L);
        when(transactionRepository.findAccountsAboveTransactionThresholdPaged(5L, 10, 0L))
                .thenReturn(List.<Object[]>of(new Object[]{
                        10L, "S00010", "SAVINGS", "ACTIVE",
                        2L, "Alan Turing", 9L, new BigDecimal("1800.00")
                }));

        var page = reportService.getAccountsAboveThreshold(5L, PageRequest.of(0, 10));

        assertEquals(1L, page.getTotalElements());
        assertEquals(1, page.getTotalPages());
        assertEquals(true, page.isFirst());
        assertEquals(true, page.isLast());
        assertEquals(1, page.getContent().size());
        assertEquals("S00010", page.getContent().get(0).accountNumber());
        assertEquals(9L, page.getContent().get(0).transactionCount());

        assertThrows(
                InvalidTransactionException.class,
                () -> reportService.getAccountsAboveThreshold(-1L, PageRequest.of(0, 10)));
        assertThrows(
                InvalidTransactionException.class,
                () -> reportService.getAccountsAboveThreshold(1_000_001L, PageRequest.of(0, 10)));
    }

    @Test
    void customerSearchParsesPrefixedCustomerIdAndBoundsResults() {
        Timestamp created = Timestamp.valueOf(LocalDateTime.of(2026, 12, 1, 9, 30));
        when(customerRepository.searchForReports(
                eq("cus-12"), eq(12L), any(Pageable.class)))
                .thenReturn(List.<Object[]>of(new Object[]{
                        12L, "Ada", "Lovelace", "ada@example.com",
                        CustomerStatus.ACTIVE, created, 2L
                }));

        var results = reportService.searchCustomers(" CUS-12 ", 200);

        assertEquals(1, results.size());
        assertEquals(12L, results.get(0).customerId());
        assertEquals("Ada Lovelace", results.get(0).fullName());
        assertEquals("ACTIVE", results.get(0).status());
        assertEquals(2L, results.get(0).accountCount());
        verify(customerRepository).searchForReports(
                eq("cus-12"), eq(12L), eq(PageRequest.of(0, 50)));

        assertThrows(
                InvalidTransactionException.class,
                () -> reportService.searchCustomers("x".repeat(101), 10));
        assertThrows(
                InvalidTransactionException.class,
                () -> reportService.searchCustomers("ada", 0));
    }

    @Test
    void customerTransactionsValidatesExistenceAndDelegatesToPagedRepository() {
        when(customerRepository.existsById(99L)).thenReturn(false);
        assertThrows(
                CustomerNotFoundException.class,
                () -> reportService.getCustomerTransactions(
                        99L, PageRequest.of(0, 10), null, null, null));

        assertThrows(
                InvalidTransactionException.class,
                () -> reportService.getCustomerTransactions(
                        0L, PageRequest.of(0, 10), null, null, null));

        when(customerRepository.existsById(7L)).thenReturn(true);
        Account from = new Account();
        from.setAccountNumber("S00007");
        from.setAccountType(AccountType.SAVINGS);
        Transaction tx = new Transaction();
        tx.setTransactionId(55L);
        tx.setTransactionReference("TXN-55");
        tx.setTransactionType(TransactionType.WITHDRAWAL);
        tx.setFromAccount(from);
        tx.setAmount(new BigDecimal("250.00"));
        tx.setStatus(TransactionStatus.REJECTED);
        tx.setFailureReason("Account is frozen");

        Pageable pageable = PageRequest.of(0, 10);
        when(transactionRepository.findCustomerTransactions(
                7L, TransactionType.WITHDRAWAL, TransactionStatus.REJECTED,
                "txn-55", pageable))
                .thenReturn(new PageImpl<>(List.of(tx), pageable, 1));

        var page = reportService.getCustomerTransactions(
                7L, pageable, TransactionType.WITHDRAWAL,
                TransactionStatus.REJECTED, " TXN-55 ");

        assertEquals(1, page.getTotalElements());
        assertEquals("REJECTED", page.getContent().get(0).status());
        assertEquals("Account is frozen", page.getContent().get(0).failureReason());
        assertTrue(page.getContent().get(0).fromAccountNumber().equals("S00007"));
    }
}
