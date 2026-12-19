
package com.banking.transaction;

import com.banking.transaction.config.DatabaseRouteContext;
import com.banking.transaction.config.DatabaseRoutingDataSource;
import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.service.AccountService;
import com.banking.transaction.service.BenchmarkCoordinatorService;
import com.banking.transaction.service.BenchmarkExecutionGate;
import com.banking.transaction.service.SimulationBenchmarkService;
import com.banking.transaction.service.TransactionSimulatorService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BenchmarkCoordinatorServiceTest {

    private AccountService accountService;
    private TransactionSimulatorService simulatorService;
    private SimulationBenchmarkService benchmarkService;
    private BenchmarkExecutionGate executionGate;
    private DatabaseRoutingDataSource databaseRoutingDataSource;
    private BenchmarkCoordinatorService coordinatorService;

    @BeforeEach
    void setUp() {
        accountService = mock(AccountService.class);
        simulatorService = mock(TransactionSimulatorService.class);
        benchmarkService = mock(SimulationBenchmarkService.class);
        databaseRoutingDataSource =
                mock(DatabaseRoutingDataSource.class);

        executionGate = new BenchmarkExecutionGate();

        coordinatorService = new BenchmarkCoordinatorService(
                accountService,
                simulatorService,
                benchmarkService,
                executionGate,
                databaseRoutingDataSource
        );
    }

    @Test
    void shouldResetBalancesBeforeRunningSimulation() {

        TransactionSimulationResult result =
                mock(TransactionSimulationResult.class);

        when(simulatorService.simulateTransactions(100, 5))
                .thenAnswer(invocation -> {
                    assertTrue(DatabaseRouteContext
                            .isBenchmarkDatabaseActive());
                    return result;
                });
        doAnswer(invocation -> {
            assertTrue(DatabaseRouteContext.isBenchmarkDatabaseActive());
            return null;
        }).when(accountService).resetBalancesToBaseline();
        when(benchmarkService.saveBenchmark(result))
                .thenAnswer(invocation -> {
                    assertTrue(DatabaseRouteContext
                            .isBenchmarkDatabaseActive());
                    return null;
                });

        TransactionSimulationResult actual =
                coordinatorService.runBenchmark(100, 5);

        assertSame(result, actual);

        var order = inOrder(
                accountService,
                simulatorService,
                benchmarkService
        );

        order.verify(accountService).resetBalancesToBaseline();
        order.verify(simulatorService).simulateTransactions(100, 5);
        order.verify(benchmarkService).saveBenchmark(result);

        assertFalse(executionGate.isBenchmarkActive());
        assertFalse(DatabaseRouteContext.isBenchmarkDatabaseActive());
        verify(databaseRoutingDataSource)
                .verifyBenchmarkDatabaseAvailable();
    }

    @Test
    void shouldNotResetBalancesWhenBenchmarkDatabaseIsUnavailable() {
        doThrow(new IllegalStateException("Benchmark database unavailable"))
                .when(databaseRoutingDataSource)
                .verifyBenchmarkDatabaseAvailable();

        assertThrows(IllegalStateException.class,
                () -> coordinatorService.runBenchmark(100, 5));

        verifyNoInteractions(
                accountService,
                simulatorService,
                benchmarkService);
        assertFalse(executionGate.isBenchmarkActive());
        assertFalse(DatabaseRouteContext.isBenchmarkDatabaseActive());
    }

    @Test
    void shouldBlockNormalTransactionsDuringBenchmark() {

        when(simulatorService.simulateTransactions(100, 5))
                .thenAnswer(invocation -> {

                    assertTrue(executionGate.isBenchmarkActive());

                    assertThrows(
                            IllegalStateException.class,
                            () -> executionGate.executeNormalTransaction(
                                    () -> "NORMAL TRANSACTION"
                            )
                    );

                    return mock(TransactionSimulationResult.class);
                });

        coordinatorService.runBenchmark(100, 5);

        assertFalse(executionGate.isBenchmarkActive());

        assertEquals(
                "NORMAL TRANSACTION",
                executionGate.executeNormalTransaction(
                        () -> "NORMAL TRANSACTION"
                )
        );
    }

    @Test
    void shouldNotRunSimulationWhenBaselineResetFails() {

        doThrow(new IllegalStateException("Baseline mismatch"))
                .when(accountService).resetBalancesToBaseline();

        assertThrows(
                IllegalStateException.class,
                () -> coordinatorService.runBenchmark(100, 5)
        );

        verifyNoInteractions(simulatorService, benchmarkService);

        assertFalse(executionGate.isBenchmarkActive());
        assertFalse(DatabaseRouteContext.isBenchmarkDatabaseActive());
    }

    @Test
    void shouldNotSaveBenchmarkWhenSimulationFails() {

        when(simulatorService.simulateTransactions(100, 5))
                .thenThrow(new RuntimeException("Simulation failed"));

        assertThrows(
                RuntimeException.class,
                () -> coordinatorService.runBenchmark(100, 5)
        );

        verify(benchmarkService, never()).saveBenchmark(any());

        assertFalse(executionGate.isBenchmarkActive());
        assertFalse(DatabaseRouteContext.isBenchmarkDatabaseActive());
    }

    @Test
    void shouldReleaseLockAfterFailure() {

        when(simulatorService.simulateTransactions(100, 5))
                .thenThrow(new RuntimeException("Simulation failed"))
                .thenReturn(mock(TransactionSimulationResult.class));

        assertThrows(
                RuntimeException.class,
                () -> coordinatorService.runBenchmark(100, 5)
        );

        assertDoesNotThrow(
                () -> coordinatorService.runBenchmark(100, 5)
        );
    }

    @Test
    void shouldRejectConcurrentBenchmarkRequest() throws Exception {

        CountDownLatch simulationStarted = new CountDownLatch(1);
        CountDownLatch releaseSimulation = new CountDownLatch(1);

        when(simulatorService.simulateTransactions(100, 5))
                .thenAnswer(invocation -> {
                    simulationStarted.countDown();

                    assertTrue(
                            releaseSimulation.await(5, TimeUnit.SECONDS)
                    );

                    return mock(TransactionSimulationResult.class);
                });

        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<TransactionSimulationResult> firstRun =
                    executor.submit(
                            () -> coordinatorService.runBenchmark(100, 5)
                    );

            assertTrue(
                    simulationStarted.await(5, TimeUnit.SECONDS)
            );

            assertThrows(
                    IllegalStateException.class,
                    () -> coordinatorService.runBenchmark(100, 5)
            );

            releaseSimulation.countDown();

            assertNotNull(firstRun.get(5, TimeUnit.SECONDS));

        } finally {
            releaseSimulation.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void shouldForwardProgressListenerInBenchmarkDatabaseScope() {
        TransactionSimulatorService.ProgressListener listener =
                (completed, total, succeeded, failed) -> { };
        TransactionSimulationResult expected =
                mock(TransactionSimulationResult.class);

        when(simulatorService.simulateTransactions(500, 5, listener))
                .thenAnswer(invocation -> {
                    assertTrue(DatabaseRouteContext.isBenchmarkDatabaseActive());
                    return expected;
                });

        TransactionSimulationResult actual =
                coordinatorService.runBenchmark(500, 5, listener);

        assertSame(expected, actual);
        verify(accountService).resetBalancesToBaseline();
        verify(simulatorService).simulateTransactions(500, 5, listener);
        verify(benchmarkService).saveBenchmark(expected);
        assertFalse(DatabaseRouteContext.isBenchmarkDatabaseActive());
    }
}
