package com.banking.transaction;

import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.TransactionStatus;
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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    void dashboardCountsAllApplicationStatuses() {
        when(customerRepository.count()).thenReturn(1L);
        when(accountRepository.count()).thenReturn(2L);
        when(transactionRepository.count()).thenReturn(10L);
        when(applicationRepository.countByStatus(
                AccountApplicationStatus.PENDING)).thenReturn(0L);
        when(applicationRepository.countByStatus(
                AccountApplicationStatus.APPROVED)).thenReturn(2L);
        when(applicationRepository.countByStatus(
                AccountApplicationStatus.REJECTED)).thenReturn(1L);
        when(transactionRepository.countByStatus(
                TransactionStatus.PENDING)).thenReturn(2L);
        when(transactionRepository.countByStatus(
                TransactionStatus.SUCCESS)).thenReturn(3L);
        when(transactionRepository.countByStatus(
                TransactionStatus.FAILED)).thenReturn(4L);
        when(transactionRepository.countByStatus(
                TransactionStatus.REJECTED)).thenReturn(1L);

        var dashboard = dashboardService.getDashboard();

        assertEquals(0L, dashboard.pendingApplications());
        assertEquals(2L, dashboard.approvedApplications());
        assertEquals(1L, dashboard.rejectedApplications());
        assertEquals(10L, dashboard.totalTransactions());
        assertEquals(3L, dashboard.successfulTransactions());
        assertEquals(4L, dashboard.failedTransactions());
        assertEquals(2L, dashboard.pendingTransactions());
        assertEquals(1L, dashboard.rejectedTransactions());
    }

    @Test
    void transactionHistoryRequestsNewestFirstOrder() {
        when(transactionRepository.findAllByOrderByCreatedAtDesc())
                .thenReturn(List.of());

        assertEquals(List.of(), dashboardService.getTransactions());

        verify(transactionRepository).findAllByOrderByCreatedAtDesc();
        verify(transactionRepository, never()).findAll();
    }
}
