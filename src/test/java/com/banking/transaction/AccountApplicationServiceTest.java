
package com.banking.transaction;

import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;

import com.banking.transaction.repository.AccountApplicationRepository;
import com.banking.transaction.repository.CustomerRepository;

import com.banking.transaction.service.AccountNumberApprovalAttempt;
import com.banking.transaction.service.AccountApplicationService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountApplicationServiceTest {

    @Mock
    private AccountApplicationRepository applicationRepository;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private AccountNumberApprovalAttempt approvalAttempt;

    @InjectMocks
    private AccountApplicationService applicationService;

    private AccountApplication application;
    private Customer customer;

    @BeforeEach
    void setUp() {
        application = mock(AccountApplication.class);
        customer = mock(Customer.class);
    }

    @Test
    void shouldGenerateDifferentAccountNumbersForApprovals() {
        when(applicationRepository.findById(1L))
                .thenReturn(Optional.of(application));
        when(applicationRepository.findById(2L))
                .thenReturn(Optional.of(application));
        when(application.getStatus())
                .thenReturn(AccountApplicationStatus.PENDING);
        when(approvalAttempt.accountNumberExists(anyString())).thenReturn(false);
        when(approvalAttempt.approve(eq(1L), anyString()))
                .thenReturn(application);
        when(approvalAttempt.approve(eq(2L), anyString()))
                .thenReturn(application);

        applicationService.approveApplication(1L);
        applicationService.approveApplication(2L);

        var accountNumberCaptor =
                org.mockito.ArgumentCaptor.forClass(String.class);
        verify(approvalAttempt, times(2))
                .approve(anyLong(), accountNumberCaptor.capture());
        String first = accountNumberCaptor.getAllValues().get(0);
        String second = accountNumberCaptor.getAllValues().get(1);
        assertNotEquals(first, second);
        assertEquals(16, first.length());
        assertEquals(16, second.length());
    }

    @Test
    void shouldRetryAccountNumberCollision() {
        when(applicationRepository.findById(1L))
                .thenReturn(Optional.of(application));
        when(application.getStatus())
                .thenReturn(AccountApplicationStatus.PENDING);
        when(approvalAttempt.accountNumberExists(anyString()))
                .thenReturn(true, false);
        when(approvalAttempt.approve(eq(1L), anyString()))
                .thenReturn(application);

        AccountApplication result = applicationService.approveApplication(1L);

        verify(approvalAttempt, times(2)).accountNumberExists(anyString());
        verify(approvalAttempt).approve(eq(1L), anyString());
        assertSame(application, result);
    }

    @Test
    void shouldRetryAccountNumberDatabaseConstraintCollision() {
        when(applicationRepository.findById(1L))
                .thenReturn(Optional.of(application));
        when(application.getStatus())
                .thenReturn(AccountApplicationStatus.PENDING);
        when(approvalAttempt.accountNumberExists(anyString()))
                .thenReturn(false, true, false);
        when(approvalAttempt.approve(eq(1L), anyString()))
                .thenThrow(new DataIntegrityViolationException(
                        "Duplicate account number"))
                .thenReturn(application);

        assertSame(application, applicationService.approveApplication(1L));

        verify(approvalAttempt, times(3)).accountNumberExists(anyString());
        verify(approvalAttempt, times(2)).approve(eq(1L), anyString());
    }

    @Test
    void shouldRejectApplicationWithoutCreatingAccount() {

        when(applicationRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(application));

        when(application.getStatus())
                .thenReturn(AccountApplicationStatus.PENDING);

        when(applicationRepository.save(application))
                .thenReturn(application);

        AccountApplication result =
                applicationService.rejectApplication(
                        2L,
                        "Submitted documents are incomplete."
                );

        verify(application).setStatus(AccountApplicationStatus.REJECTED);

        verify(application).setRejectionReason(
                "Submitted documents are incomplete.");

        verify(application).setReviewedAt(any());

        verify(approvalAttempt, never()).approve(anyLong(), anyString());

        assertSame(application, result);
    }

    @Test
    void shouldNotApproveAlreadyApprovedApplication() {
        when(applicationRepository.findById(1L))
                .thenReturn(Optional.of(application));
        when(application.getStatus())
                .thenReturn(AccountApplicationStatus.APPROVED);

        assertThrows(
                IllegalStateException.class,
                () -> applicationService.approveApplication(1L)
        );
        verify(approvalAttempt, never()).accountNumberExists(anyString());
        verify(approvalAttempt, never()).approve(anyLong(), anyString());
    }

    @Test
    void shouldNotRejectAlreadyRejectedApplication() {

        when(applicationRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(application));

        when(application.getStatus())
                .thenReturn(AccountApplicationStatus.REJECTED);

        assertThrows(
                IllegalStateException.class,
                () -> applicationService.rejectApplication(
                        2L, "Invalid documents")
        );

        verify(approvalAttempt, never()).approve(anyLong(), anyString());
        verify(applicationRepository, never()).save(any());
    }

    @Test
    void shouldRejectBlankRejectionReason() {

        when(applicationRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(application));

        when(application.getStatus())
                .thenReturn(AccountApplicationStatus.PENDING);

        assertThrows(
                IllegalArgumentException.class,
                () -> applicationService.rejectApplication(2L, "   ")
        );

        verify(application).getStatus();
        verify(applicationRepository, never()).save(any());
        verify(approvalAttempt, never()).approve(anyLong(), anyString());
    }

    @Test
    void shouldAssignApplicationReferenceWhenSubmitted() {
        when(customerRepository.findById(10L)).thenReturn(Optional.of(customer));
        when(applicationRepository
                .findByCustomerCustomerIdAndStatus(
                        10L, AccountApplicationStatus.PENDING))
                .thenReturn(List.of());
        when(applicationRepository.existsByApplicationReference(anyString()))
                .thenReturn(false);
        when(applicationRepository.save(any(AccountApplication.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AccountApplication submitted = applicationService.submitApplication(
                10L, AccountType.SAVINGS);

        assertTrue(submitted.getApplicationReference().startsWith("APP-"));
        assertEquals(36, submitted.getApplicationReference().length());
    }
}
