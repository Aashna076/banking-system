
package com.banking.transaction;

import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.service.AccountService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.jdbc.core.JdbcTemplate;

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
}
