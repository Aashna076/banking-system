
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
import org.mockito.stubbing.Answer;
import org.mockito.invocation.Invocation;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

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

        TransactionSimulationResult result =
                simulatorService.simulateTransactions(100, 5);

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
    void shouldReportProgressAsBatchesComplete() {
        when(accountService.getAllAccounts()).thenReturn(accounts);

        java.util.List<Integer> completedCounts = new java.util.ArrayList<>();
        TransactionSimulationResult result =
                simulatorService.simulateTransactions(
                        1_500,
                        4,
                        (completed, total, succeeded, failed) -> {
                            assertEquals(1_500, total);
                            assertEquals(completed, succeeded + failed);
                            completedCounts.add(completed);
                        });

        assertEquals(1_500, result.getTotalTransactions());
        assertEquals(List.of(1_000, 1_500), completedCounts);
    }

    @Test
    void shouldGenerateUniqueRunIdForEverySimulation() {

        when(accountService.getAllAccounts())
                .thenReturn(accounts);

        TransactionSimulationResult firstResult =
                simulatorService.simulateTransactions(10, 2);

        TransactionSimulationResult secondResult =
                simulatorService.simulateTransactions(10, 2);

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
    void shouldAssignDeterministicUniqueIdempotencyKeysToSimulationTasks() {
        when(accountService.getAllAccounts())
                .thenReturn(accounts);

        TransactionSimulationResult result =
                simulatorService.simulateTransactions(100, 5);

        Set<String> idempotencyKeys = new HashSet<>();

        for (Invocation invocation
                : mockingDetails(executionService).getInvocations()) {
            String reference = invocation.getArgument(0);
            String idempotencyKey = invocation.getArgument(1);
            String taskIdentity = reference.substring("SIM-".length());

            assertTrue(reference.startsWith("SIM-" + result.getRunId() + "-"));
            assertEquals("SIM-IDEM-" + taskIdentity, idempotencyKey);
            assertTrue(idempotencyKey.length() <= 100);
            assertTrue(
                    idempotencyKeys.add(idempotencyKey),
                    "Each simulation task must have a unique idempotency key");
        }

        assertEquals(100, idempotencyKeys.size());
    }

    @Test
    void shouldCalculateThroughputUsingTotalProcessedTransactions()
            throws InterruptedException {
        when(accountService.getAllAccounts())
                .thenReturn(accounts);

        AtomicBoolean firstCall = new AtomicBoolean(true);
        Answer<Void> oneSuccessOneFailure = invocation -> {
            if (firstCall.compareAndSet(true, false)) {
                return null;
            }
            Thread.sleep(25);
            throw new RuntimeException("Simulated transaction failure");
        };

        lenient().doAnswer(oneSuccessOneFailure).when(executionService)
                .executeSimulationDeposit(
                        anyString(), anyString(), anyLong(),
                        any(BigDecimal.class));
        lenient().doAnswer(oneSuccessOneFailure).when(executionService)
                .executeSimulationWithdrawal(
                        anyString(), anyString(), anyLong(),
                        any(BigDecimal.class));
        lenient().doAnswer(oneSuccessOneFailure).when(executionService)
                .executeSimulationTransfer(
                        anyString(), anyString(), anyLong(), anyLong(),
                        any(BigDecimal.class));

        TransactionSimulationResult result =
                simulatorService.simulateTransactions(2, 1);

        assertEquals(1, result.getSuccessfulTransactions());
        assertEquals(1, result.getFailedTransactions());
        assertTrue(result.getTotalTimeMillis() >= 20);

        double expectedThroughput =
                result.getTotalTransactions()
                        / (result.getTotalTimeMillis() / 1000.0);
        assertEquals(
                expectedThroughput,
                result.getTransactionsPerSecond(),
                expectedThroughput * 0.1);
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

        lenient().doAnswer(invocation -> {
            if (shouldFail.compareAndSet(true, false)) {
                throw new RuntimeException("Simulated transaction failure");
            }
            return null;
        }).when(executionService).executeSimulationDeposit(
                anyString(), anyString(), anyLong(), any(BigDecimal.class));

        lenient().doAnswer(invocation -> {
            if (shouldFail.compareAndSet(true, false)) {
                throw new RuntimeException("Simulated transaction failure");
            }
            return null;
        }).when(executionService).executeSimulationWithdrawal(
                anyString(), anyString(), anyLong(), any(BigDecimal.class));

        lenient().doAnswer(invocation -> {
            if (shouldFail.compareAndSet(true, false)) {
                throw new RuntimeException("Simulated transaction failure");
            }
            return null;
        }).when(executionService).executeSimulationTransfer(
                anyString(), anyString(), anyLong(), anyLong(),
                any(BigDecimal.class));

        TransactionSimulationResult result =
                simulatorService.simulateTransactions(100, 5);

        assertEquals(100, result.getTotalTransactions());
        assertEquals(99, result.getSuccessfulTransactions());
        assertEquals(1, result.getFailedTransactions());

        assertEquals(
                100,
                result.getSuccessfulTransactions()
                        + result.getFailedTransactions());

        assertNotNull(result.getRunId());
    }

    @Test
    void shouldWaitForWorkerTerminationWhenSimulationIsInterrupted()
            throws InterruptedException {

        when(accountService.getAllAccounts())
                .thenReturn(accounts);

        CountDownLatch workerStarted = new CountDownLatch(1);
        CountDownLatch workerInterrupted = new CountDownLatch(1);
        CountDownLatch allowWorkerFinish = new CountDownLatch(1);
        CountDownLatch simulationFinished = new CountDownLatch(1);

        AtomicBoolean interruptionRestored = new AtomicBoolean(false);
        AtomicReference<Throwable> simulationFailure =
                new AtomicReference<>();

        Answer<Void> blockingAnswer = invocation -> {

            workerStarted.countDown();

            try {
                allowWorkerFinish.await();

            } catch (InterruptedException exception) {

                workerInterrupted.countDown();

                boolean released = false;

                while (!released) {
                    try {
                        allowWorkerFinish.await();
                        released = true;
                    } catch (InterruptedException ignored) {
                        // Continue waiting until the test releases the worker.
                    }
                }
            }

            return null;
        };

        lenient().doAnswer(blockingAnswer).when(executionService)
                .executeSimulationDeposit(
                        anyString(), anyString(), anyLong(),
                        any(BigDecimal.class));

        lenient().doAnswer(blockingAnswer).when(executionService)
                .executeSimulationWithdrawal(
                        anyString(), anyString(), anyLong(),
                        any(BigDecimal.class));

        lenient().doAnswer(blockingAnswer).when(executionService)
                .executeSimulationTransfer(
                        anyString(), anyString(), anyLong(), anyLong(),
                        any(BigDecimal.class));

        Thread simulatorThread = new Thread(() -> {

            try {
                simulatorService.simulateTransactions(100, 1);

            } catch (Throwable exception) {

                simulationFailure.set(exception);

                interruptionRestored.set(
                        Thread.currentThread().isInterrupted());

            } finally {
                simulationFinished.countDown();
            }

        }, "simulation-test-thread");

        simulatorThread.start();

        try {

            assertTrue(
                    workerStarted.await(5, TimeUnit.SECONDS),
                    "Worker did not start");

            simulatorThread.interrupt();

            assertTrue(
                    workerInterrupted.await(5, TimeUnit.SECONDS),
                    "Worker did not receive shutdown interruption");

            assertFalse(
                    simulationFinished.await(200, TimeUnit.MILLISECONDS),
                    "Simulation returned before worker termination");

        } finally {

            allowWorkerFinish.countDown();

            simulatorThread.join(5000);
        }

        assertFalse(
                simulatorThread.isAlive(),
                "Simulation thread did not terminate");

        assertTrue(
                simulationFinished.getCount() == 0,
                "Simulation did not finish");

        assertTrue(
                simulationFailure.get() instanceof IllegalStateException,
                "Simulation should report interruption");

        assertTrue(
                interruptionRestored.get(),
                "Interrupt status should be restored after cleanup");
    }
}
