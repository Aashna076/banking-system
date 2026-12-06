package com.banking.transaction;

import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.exception.InsufficientBalanceException;
import com.banking.transaction.exception.InvalidTransactionException;
import com.banking.transaction.service.BenchmarkExecutionGate;
import com.banking.transaction.service.FailureLoggingService;
import com.banking.transaction.service.TransactionExecutionService;
import com.banking.transaction.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.longThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionExecutionServiceTest {

    @Mock
    private TransactionService transactionService;

    @Mock
    private FailureLoggingService failureLoggingService;

    @Test
    void customerBusinessRejectionIsPersistedAndOriginalErrorPropagates() {
        TransactionExecutionService executionService =
                new TransactionExecutionService(
                        transactionService,
                        failureLoggingService,
                        new BenchmarkExecutionGate());
        BigDecimal amount = new BigDecimal("7000.00");
        InsufficientBalanceException rejection =
                new InsufficientBalanceException("Insufficient balance");
        when(transactionService.withdraw(
                "TXN-REJECTED", "IDEM-REJECTED", 10L, amount))
                .thenThrow(rejection);

        assertSame(
                rejection,
                assertThrows(
                        InsufficientBalanceException.class,
                        () -> executionService.executeWithdrawal(
                                "TXN-REJECTED",
                                "IDEM-REJECTED",
                                10L,
                                amount)));

        verify(failureLoggingService).logRejected(
                eq("TXN-REJECTED"),
                eq("IDEM-REJECTED"),
                eq(10L),
                isNull(),
                eq(TransactionType.WITHDRAWAL),
                eq(amount),
                eq("Insufficient balance"),
                longThat(duration -> duration >= 0));
        verify(failureLoggingService, never()).logFailure(
                anyString(), any(), any(), any(), any(), anyString(),
                anyString(), anyLong());
    }

    @Test
    void invalidPrecisionIsRejectedWithoutWritingAnUnrepresentableLedgerRow() {
        TransactionExecutionService executionService =
                new TransactionExecutionService(
                        transactionService,
                        failureLoggingService,
                        new BenchmarkExecutionGate());
        BigDecimal amount = new BigDecimal("1.001");
        InvalidTransactionException rejection =
                new InvalidTransactionException("Invalid monetary precision");
        when(transactionService.deposit(
                "TXN-PRECISION", "IDEM-PRECISION", 10L, amount))
                .thenThrow(rejection);

        assertSame(
                rejection,
                assertThrows(
                        InvalidTransactionException.class,
                        () -> executionService.executeDeposit(
                                "TXN-PRECISION",
                                "IDEM-PRECISION",
                                10L,
                                amount)));

        verifyNoInteractions(failureLoggingService);
    }

    @Test
    void simulatedBusinessRejectionRemainsAFailedBenchmarkOperation() {
        TransactionExecutionService executionService =
                new TransactionExecutionService(
                        transactionService,
                        failureLoggingService,
                        new BenchmarkExecutionGate());
        BigDecimal amount = new BigDecimal("7000.00");
        InsufficientBalanceException rejection =
                new InsufficientBalanceException("Insufficient balance");
        when(transactionService.withdraw(
                "SIM-REJECTED", "SIM-IDEM-REJECTED", 10L, amount))
                .thenThrow(rejection);

        assertSame(
                rejection,
                assertThrows(
                        InsufficientBalanceException.class,
                        () -> executionService.executeSimulationWithdrawal(
                                "SIM-REJECTED",
                                "SIM-IDEM-REJECTED",
                                10L,
                                amount)));

        verify(failureLoggingService).logFailure(
                eq("SIM-REJECTED"),
                eq(10L),
                isNull(),
                eq(TransactionType.WITHDRAWAL),
                eq(amount),
                eq("INSUFFICIENT_BALANCE"),
                eq("Insufficient balance"),
                anyLong());
        verify(failureLoggingService, never()).logRejected(
                anyString(), anyString(), any(), any(), any(), any(),
                anyString(), anyLong());
    }

    @Test
    void simulatedOperationsForwardTheirIdempotencyKeys() {
        TransactionExecutionService executionService =
                new TransactionExecutionService(
                        transactionService,
                        failureLoggingService,
                        new BenchmarkExecutionGate());
        BigDecimal amount = new BigDecimal("25.00");

        executionService.executeSimulationDeposit(
                "SIM-DEPOSIT", "SIM-IDEM-DEPOSIT", 10L, amount);
        executionService.executeSimulationWithdrawal(
                "SIM-WITHDRAWAL", "SIM-IDEM-WITHDRAWAL", 10L, amount);
        executionService.executeSimulationTransfer(
                "SIM-TRANSFER", "SIM-IDEM-TRANSFER", 10L, 20L, amount);

        verify(transactionService).deposit(
                "SIM-DEPOSIT", "SIM-IDEM-DEPOSIT", 10L, amount);
        verify(transactionService).withdraw(
                "SIM-WITHDRAWAL", "SIM-IDEM-WITHDRAWAL", 10L, amount);
        verify(transactionService).transfer(
                "SIM-TRANSFER", "SIM-IDEM-TRANSFER", 10L, 20L, amount);
    }

    @Test
    void recoverableIdempotentConflictPropagatesWithoutWritingFailureRow() {
        TransactionExecutionService executionService =
                new TransactionExecutionService(
                        transactionService,
                        failureLoggingService,
                        new BenchmarkExecutionGate());
        BigDecimal amount = new BigDecimal("100.00");
        DataIntegrityViolationException conflict =
                new DataIntegrityViolationException("Duplicate idempotency_key");
        when(transactionService.deposit(
                "TXN-CONFLICT", "IDEM-CONFLICT", 10L, amount))
                .thenThrow(conflict);

        assertSame(
                conflict,
                assertThrows(
                        DataIntegrityViolationException.class,
                        () -> executionService.executeDeposit(
                                "TXN-CONFLICT",
                                "IDEM-CONFLICT",
                                10L,
                                amount)));

        verifyNoInteractions(failureLoggingService);
    }

    @Test
    void doesNotFailWithSelfSuppressionWhenFailureLoggingThrowsSameException() {
        TransactionExecutionService executionService =
                new TransactionExecutionService(
                        transactionService,
                        failureLoggingService,
                        new BenchmarkExecutionGate());
        BigDecimal amount = new BigDecimal("100.00");
        RuntimeException sharedOutage = new RuntimeException("DB unreachable");
        when(transactionService.deposit(
                "TXN-OUTAGE", "IDEM-OUTAGE", 10L, amount))
                .thenThrow(sharedOutage);
        doThrow(sharedOutage).when(failureLoggingService).logFailure(
                anyString(), any(), any(), any(), any(), anyString(),
                anyString(), anyLong());

        RuntimeException thrown = assertThrows(
                RuntimeException.class,
                () -> executionService.executeDeposit(
                        "TXN-OUTAGE", "IDEM-OUTAGE", 10L, amount));

        assertSame(sharedOutage, thrown);
    }
}
