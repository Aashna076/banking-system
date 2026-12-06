package com.banking.transaction;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.repository.AccountApplicationRepository;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.service.AccountNumberApprovalAttempt;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountNumberApprovalAttemptTest {

    @Mock
    private AccountApplicationRepository applicationRepository;

    @Mock
    private AccountRepository accountRepository;

    @InjectMocks
    private AccountNumberApprovalAttempt approvalAttempt;

    private AccountApplication application;
    private Customer customer;

    @BeforeEach
    void setUp() {
        customer = new Customer();
        application = new AccountApplication();
        application.setCustomer(customer);
        application.setAccountType(AccountType.SAVINGS);
        application.setStatus(AccountApplicationStatus.PENDING);

        when(applicationRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(application));
    }

    @Test
    void approvalCreatesLinkedActiveAccountAndMarksApplicationApproved() {
        when(accountRepository.saveAndFlush(any(Account.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(applicationRepository.save(application)).thenReturn(application);

        AccountApplication result =
                approvalAttempt.approve(1L, "1023456789012345");

        ArgumentCaptor<Account> accountCaptor =
                ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).saveAndFlush(accountCaptor.capture());
        Account account = accountCaptor.getValue();

        assertSame(customer, account.getCustomer());
        assertSame(application, account.getApplication());
        assertEquals("1023456789012345", account.getAccountNumber());
        assertEquals(AccountStatus.ACTIVE, account.getStatus());
        assertEquals(0, account.getBalance().compareTo(BigDecimal.ZERO));
        assertEquals(AccountApplicationStatus.APPROVED, result.getStatus());
        assertSame(account, result.getAccount());
    }

    @Test
    void reprocessingApprovedApplicationDoesNotCreateAnotherAccount() {
        application.setStatus(AccountApplicationStatus.APPROVED);

        assertThrows(
                IllegalStateException.class,
                () -> approvalAttempt.approve(1L, "1023456789012345"));

        verify(accountRepository, never()).saveAndFlush(any(Account.class));
    }
}
