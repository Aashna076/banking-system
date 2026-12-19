
package com.banking.transaction;

import com.banking.transaction.dto.AdminAccountResponse;
import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.exception.AccountNotFoundException;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.service.AccountService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @InjectMocks
    private AccountService accountService;

    @BeforeEach
    void setUp() {
        // Mocks are initialized by MockitoExtension
    }

    @Test
    void shouldResetBalancesToBaselineSuccessfully() {

        when(jdbcTemplate.queryForObject(
                anyString(), eq(Integer.class)
        )).thenReturn(0, 0);

        when(jdbcTemplate.update(anyString())).thenReturn(12);

        assertDoesNotThrow(
                () -> accountService.resetBalancesToBaseline()
        );

        verify(jdbcTemplate, times(2))
                .queryForObject(anyString(), eq(Integer.class));

        verify(jdbcTemplate).update(anyString());
    }

    @Test
    void shouldRejectResetWhenBaselineAccountIsMissing() {

        when(jdbcTemplate.queryForObject(
                anyString(), eq(Integer.class)
        )).thenReturn(1, 0);

        assertThrows(
                IllegalStateException.class,
                () -> accountService.resetBalancesToBaseline()
        );

        verify(jdbcTemplate, never()).update(anyString());
    }

    @Test
    void shouldRejectResetWhenExtraBaselineAccountExists() {

        when(jdbcTemplate.queryForObject(
                anyString(), eq(Integer.class)
        )).thenReturn(0, 1);

        assertThrows(
                IllegalStateException.class,
                () -> accountService.resetBalancesToBaseline()
        );

        verify(jdbcTemplate, never()).update(anyString());
    }

    @Test
    void shouldFreezeActiveAccountSuccessfully() {
        Account account = sampleAccount(10L, AccountStatus.ACTIVE);
        when(accountRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(account));
        when(accountRepository.save(account)).thenReturn(account);

        AdminAccountResponse response = accountService.freezeAccount(10L);

        assertEquals(AccountStatus.FROZEN, account.getStatus());
        assertEquals("FROZEN", response.status());
        assertEquals(10L, response.accountId());
        verify(accountRepository).save(account);
    }

    @Test
    void shouldUnfreezeFrozenAccountSuccessfully() {
        Account account = sampleAccount(10L, AccountStatus.FROZEN);
        when(accountRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(account));
        when(accountRepository.save(account)).thenReturn(account);

        AdminAccountResponse response = accountService.unfreezeAccount(10L);

        assertEquals(AccountStatus.ACTIVE, account.getStatus());
        assertEquals("ACTIVE", response.status());
        assertEquals(10L, response.accountId());
        verify(accountRepository).save(account);
    }

    @Test
    void shouldRejectFreezingAlreadyFrozenOrInactiveAccount() {
        Account frozen = sampleAccount(10L, AccountStatus.FROZEN);
        when(accountRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(frozen));

        assertThrows(
                IllegalStateException.class,
                () -> accountService.freezeAccount(10L));

        Account inactive = sampleAccount(11L, AccountStatus.INACTIVE);
        when(accountRepository.findByIdForUpdate(11L))
                .thenReturn(Optional.of(inactive));

        assertThrows(
                IllegalStateException.class,
                () -> accountService.freezeAccount(11L));

        verify(accountRepository, never()).save(any());
    }

    @Test
    void shouldRejectUnfreezingAlreadyActiveOrInactiveAccount() {
        Account active = sampleAccount(10L, AccountStatus.ACTIVE);
        when(accountRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(active));

        assertThrows(
                IllegalStateException.class,
                () -> accountService.unfreezeAccount(10L));

        Account inactive = sampleAccount(11L, AccountStatus.INACTIVE);
        when(accountRepository.findByIdForUpdate(11L))
                .thenReturn(Optional.of(inactive));

        assertThrows(
                IllegalStateException.class,
                () -> accountService.unfreezeAccount(11L));

        verify(accountRepository, never()).save(any());
    }

    @Test
    void shouldRejectFreezeOrUnfreezeWhenAccountMissingOrIdInvalid() {
        assertThrows(
                IllegalArgumentException.class,
                () -> accountService.freezeAccount(0L));
        assertThrows(
                IllegalArgumentException.class,
                () -> accountService.unfreezeAccount(null));

        when(accountRepository.findByIdForUpdate(999L))
                .thenReturn(Optional.empty());

        assertThrows(
                AccountNotFoundException.class,
                () -> accountService.freezeAccount(999L));
        assertThrows(
                AccountNotFoundException.class,
                () -> accountService.unfreezeAccount(999L));
    }

    private Account sampleAccount(Long accountId, AccountStatus status) {
        Customer customer = new Customer();
        customer.setCustomerId(1L);
        customer.setFirstName("Jane");
        customer.setLastName("Doe");

        Account account = new Account();
        account.setAccountId(accountId);
        account.setAccountNumber("ACC" + accountId);
        account.setCustomer(customer);
        account.setAccountType(AccountType.SAVINGS);
        account.setBalance(new BigDecimal("2500.00"));
        account.setStatus(status);
        return account;
    }
}
