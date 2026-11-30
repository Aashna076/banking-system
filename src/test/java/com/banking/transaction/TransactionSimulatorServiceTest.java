
package com.banking.transaction;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.entity.Account;
import com.banking.transaction.service.AccountService;
import com.banking.transaction.service.TransactionExecutionService;
import com.banking.transaction.service.TransactionSimulatorService;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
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

        TransactionSimulationResult result = simulatorService.simulateTransactions(100, 5);

        assertEquals(100, result.getTotalTransactions());
        assertEquals(5, result.getWorkerThreads());

        assertEquals(100, result.getSuccessfulTransactions());
        assertEquals(0, result.getFailedTransactions());

        assertEquals(
                100,
                result.getSuccessfulTransactions()
                        + result.getFailedTransactions());

        assertNotNull(result.getRunId());
        assertFalse(result.getRunId().isBlank());

        assertEquals(20261130L, result.getWorkloadSeed());

        assertTrue(result.getTotalTimeMillis() >= 0);
        assertTrue(result.getTransactionsPerSecond() >= 0);

        assertEquals(
                100,
                mockingDetails(executionService).getInvocations().size());

        verify(accountService, times(1)).getAllAccounts();
    }

    @Test
    void shouldGenerateUniqueRunIdForEverySimulation() {

        when(accountService.getAllAccounts())
                .thenReturn(accounts);

        TransactionSimulationResult firstResult = simulatorService.simulateTransactions(10, 2);

        TransactionSimulationResult secondResult = simulatorService.simulateTransactions(10, 2);

        assertNotEquals(
                firstResult.getRunId(),
                secondResult.getRunId());

        assertEquals(20261130L, firstResult.getWorkloadSeed());
        assertEquals(20261130L, secondResult.getWorkloadSeed());

        assertEquals(10, firstResult.getSuccessfulTransactions()
                + firstResult.getFailedTransactions());

        assertEquals(10, secondResult.getSuccessfulTransactions()
                + secondResult.getFailedTransactions());
    }

    @Test
    void shouldRejectInvalidWorkerCount() {

        assertThrows(
                IllegalArgumentException.class,
                () -> simulatorService.simulateTransactions(100, 25));
    }

    @Test
    void shouldRejectInvalidTransactionCount() {

        assertThrows(
                IllegalArgumentException.class,
                () -> simulatorService.simulateTransactions(0, 5));
    }

    @Test
    void shouldContinueSimulationWhenSomeTransactionsFail() {

        when(accountService.getAllAccounts())
                .thenReturn(accounts);

        AtomicBoolean shouldFail = new AtomicBoolean(true);

        // Fail only the first simulation transaction.
        lenient().doAnswer(invocation -> {
            if (shouldFail.compareAndSet(true, false)) {
                throw new RuntimeException("Simulated transaction failure");
            }
            return null;
        }).when(executionService).executeSimulationDeposit(
                anyString(), anyLong(), any(BigDecimal.class));

        lenient().doAnswer(invocation -> {
            if (shouldFail.compareAndSet(true, false)) {
                throw new RuntimeException("Simulated transaction failure");
            }
            return null;
        }).when(executionService).executeSimulationWithdrawal(
                anyString(), anyLong(), any(BigDecimal.class));

        lenient().doAnswer(invocation -> {
            if (shouldFail.compareAndSet(true, false)) {
                throw new RuntimeException("Simulated transaction failure");
            }
            return null;
        }).when(executionService).executeSimulationTransfer(
                anyString(), anyLong(), anyLong(), any(BigDecimal.class));

        TransactionSimulationResult result = simulatorService.simulateTransactions(100, 5);

        assertEquals(100, result.getTotalTransactions());
        assertEquals(99, result.getSuccessfulTransactions());
        assertEquals(1, result.getFailedTransactions());

        assertEquals(
                100,
                result.getSuccessfulTransactions()
                        + result.getFailedTransactions());

        assertNotNull(result.getRunId());
    }

}
