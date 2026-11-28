
package com.banking.transaction;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.entity.Account;
import com.banking.transaction.service.AccountService;
import com.banking.transaction.service.TransactionExecutionService;
import com.banking.transaction.service.TransactionSimulatorService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionSimulatorServiceTest {

    @Mock
    private AccountService accountService;

    @Mock
    private TransactionExecutionService executionService;

    @InjectMocks
    private TransactionSimulatorService simulatorService;

    private List<Account> accounts;

    @BeforeEach
    void setUp() {

        Account account1 = new Account();
        account1.setAccountId(1L);
        account1.setBalance(new BigDecimal("10000.00"));

        Account account2 = new Account();
        account2.setAccountId(2L);
        account2.setBalance(new BigDecimal("15000.00"));

        Account account3 = new Account();
        account3.setAccountId(3L);
        account3.setBalance(new BigDecimal("20000.00"));

        accounts = List.of(account1, account2, account3);
    }

    @Test
    void shouldProcess100TransactionsSuccessfully() {

        when(accountService.getAllAccounts())
                .thenReturn(accounts);

        TransactionSimulationResult result =
                simulatorService.simulateTransactions(100, 5);

        assertEquals(100, result.getTotalTransactions());
        assertEquals(5, result.getWorkerThreads());

        assertEquals(100, result.getSuccessfulTransactions());
        assertEquals(0, result.getFailedTransactions());

        assertTrue(result.getTotalTimeMillis() >= 0);
        assertTrue(result.getTransactionsPerSecond() >= 0);
    }

    @Test
    void shouldRejectInvalidWorkerCount() {

        assertThrows(
                IllegalArgumentException.class,
                () -> simulatorService.simulateTransactions(100, 25)
        );
    }

    @Test
    void shouldRejectInvalidTransactionCount() {

        assertThrows(
                IllegalArgumentException.class,
                () -> simulatorService.simulateTransactions(0, 5)
        );
    }
}
