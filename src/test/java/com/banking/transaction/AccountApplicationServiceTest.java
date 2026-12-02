
package com.banking.transaction;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;

import com.banking.transaction.repository.AccountApplicationRepository;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.CustomerRepository;

import com.banking.transaction.service.AccountApplicationService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountApplicationServiceTest {

    @Mock
    private AccountApplicationRepository applicationRepository;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private AccountRepository accountRepository;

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
    void shouldApproveApplicationAndCreateActiveAccount() {

        when(applicationRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(application));

        when(application.getStatus())
                .thenReturn(AccountApplicationStatus.PENDING);

        when(application.getCustomer()).thenReturn(customer);

        when(application.getAccountType()).thenReturn(AccountType.SAVINGS);

        when(accountRepository.existsByAccountNumber(anyString()))
                .thenReturn(false);

        when(applicationRepository.save(application))
                .thenReturn(application);

        AccountApplication result =
                applicationService.approveApplication(1L);

        ArgumentCaptor<Account> accountCaptor =
                ArgumentCaptor.forClass(Account.class);

        verify(accountRepository).save(accountCaptor.capture());

        Account createdAccount = accountCaptor.getValue();

        assertEquals(customer, createdAccount.getCustomer());
        assertEquals(AccountType.SAVINGS, createdAccount.getAccountType());
        assertEquals(AccountStatus.ACTIVE, createdAccount.getStatus());
        assertEquals(0, createdAccount.getBalance().compareTo(
                java.math.BigDecimal.ZERO));

        assertNotNull(createdAccount.getAccountNumber());
        assertEquals(16, createdAccount.getAccountNumber().length());

        verify(application).setStatus(AccountApplicationStatus.APPROVED);
        verify(application).setReviewedAt(any());

        assertSame(application, result);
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

        verify(accountRepository, never()).save(any(Account.class));

        assertSame(application, result);
    }

    @Test
    void shouldNotApproveAlreadyApprovedApplication() {

        when(applicationRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(application));

        when(application.getStatus())
                .thenReturn(AccountApplicationStatus.APPROVED);

        assertThrows(
                IllegalStateException.class,
                () -> applicationService.approveApplication(1L)
        );

        verify(accountRepository, never()).save(any(Account.class));
        verify(applicationRepository, never()).save(any());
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

        verify(accountRepository, never()).save(any(Account.class));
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
        verify(accountRepository, never()).save(any(Account.class));
    }
}
