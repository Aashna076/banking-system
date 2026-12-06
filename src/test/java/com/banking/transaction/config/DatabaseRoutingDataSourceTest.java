package com.banking.transaction.config;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.entity.Account;
import com.banking.transaction.service.AccountService;
import com.banking.transaction.service.TransactionExecutionService;
import com.banking.transaction.service.TransactionSimulatorService;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DatabaseRoutingDataSourceTest {

    @Test
    void everySubmittedWorkerUsesOnlyTheBenchmarkRoute() throws SQLException {
        DataSource primary = mock(DataSource.class);
        DataSource benchmark = mock(DataSource.class);
        InspectableRoutingDataSource routingDataSource =
                new InspectableRoutingDataSource(primary, benchmark);
        routingDataSource.afterPropertiesSet();

        AccountService accountService = mock(AccountService.class);
        TransactionExecutionService executionService =
                mock(TransactionExecutionService.class);
        when(accountService.getAllAccounts())
                .thenReturn(List.of(account(1L), account(2L), account(3L)));

        AtomicInteger routedWorkerCalls = new AtomicInteger();
        Answer<Void> assertBenchmarkRoute = invocation -> {
            assertEquals(
                    DatabaseRouteContext.BENCHMARK_ROUTE_KEY,
                    routingDataSource.currentLookupKey());
            routingDataSource.getConnection();
            routedWorkerCalls.incrementAndGet();
            return null;
        };
        doAnswer(assertBenchmarkRoute).when(executionService)
                .executeSimulationDeposit(
                        anyString(), anyString(), anyLong(),
                        any(BigDecimal.class));
        doAnswer(assertBenchmarkRoute).when(executionService)
                .executeSimulationWithdrawal(
                        anyString(), anyString(), anyLong(),
                        any(BigDecimal.class));
        doAnswer(assertBenchmarkRoute).when(executionService)
                .executeSimulationTransfer(
                        anyString(), anyString(), anyLong(), anyLong(),
                        any(BigDecimal.class));

        TransactionSimulatorService simulator =
                new TransactionSimulatorService(
                        accountService, executionService);

        TransactionSimulationResult result =
                simulator.simulateTransactions(30, 4);

        assertEquals(30, result.getSuccessfulTransactions());
        assertEquals(0, result.getFailedTransactions());
        assertEquals(30, routedWorkerCalls.get());
        assertFalse(DatabaseRouteContext.isBenchmarkDatabaseActive());
        verify(benchmark, times(30)).getConnection();
        verify(primary, never()).getConnection();
    }

    @Test
    void normalOperationsUseThePrimaryDatasource() throws SQLException {
        DataSource primary = mock(DataSource.class);
        DataSource benchmark = mock(DataSource.class);
        DatabaseRoutingDataSource routingDataSource =
                new DatabaseRoutingDataSource(primary, benchmark);
        routingDataSource.afterPropertiesSet();

        routingDataSource.getConnection();

        verify(primary).getConnection();
    }

    @Test
    void benchmarkOperationsUseOnlyTheBenchmarkDatasource()
            throws SQLException {
        DataSource primary = mock(DataSource.class);
        DataSource benchmark = mock(DataSource.class);
        DatabaseRoutingDataSource routingDataSource =
                new DatabaseRoutingDataSource(primary, benchmark);
        routingDataSource.afterPropertiesSet();

        try (DatabaseRouteContext.Scope ignored =
                     DatabaseRouteContext.useBenchmarkDatabase()) {
            routingDataSource.getConnection();
            assertTrue(DatabaseRouteContext.isBenchmarkDatabaseActive());
        }

        verify(benchmark).getConnection();
        assertFalse(DatabaseRouteContext.isBenchmarkDatabaseActive());
    }

    @Test
    void benchmarkRouteDoesNotFallBackToThePrimaryDatasource()
            throws SQLException {
        DataSource primary = mock(DataSource.class);
        DatabaseRoutingDataSource routingDataSource =
                new DatabaseRoutingDataSource(primary, null);
        routingDataSource.afterPropertiesSet();

        try (DatabaseRouteContext.Scope ignored =
                     DatabaseRouteContext.useBenchmarkDatabase()) {
            assertThrows(IllegalStateException.class,
                    routingDataSource::getConnection);
        }

        assertFalse(DatabaseRouteContext.isBenchmarkDatabaseActive());
        verify(primary, never()).getConnection();
    }

    @Test
    void benchmarkRouteIsClearedWhenScopedWorkThrows() {
        assertThrows(IllegalStateException.class, () -> {
            try (DatabaseRouteContext.Scope ignored =
                         DatabaseRouteContext.useBenchmarkDatabase()) {
                assertTrue(DatabaseRouteContext.isBenchmarkDatabaseActive());
                throw new IllegalStateException("simulated failure");
            }
        });

        assertFalse(DatabaseRouteContext.isBenchmarkDatabaseActive());
    }

    @Test
    void workerRouteIsClearedWhenScopedWorkThrows() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();

        try {
            boolean routeCleared = worker.submit(() -> {
                try {
                    try (DatabaseRouteContext.Scope ignored =
                                 DatabaseRouteContext
                                         .useBenchmarkDatabase()) {
                        assertTrue(
                                DatabaseRouteContext
                                        .isBenchmarkDatabaseActive());
                        throw new IllegalStateException("simulated failure");
                    }
                } catch (IllegalStateException expected) {
                    return !DatabaseRouteContext
                            .isBenchmarkDatabaseActive();
                }
            }).get(5, TimeUnit.SECONDS);

            assertTrue(routeCleared);
        } finally {
            worker.shutdownNow();
        }
    }

    @Test
    void reportsUnavailableBenchmarkDatabaseWithoutRunningWork()
            throws SQLException {
        DataSource primary = mock(DataSource.class);
        DataSource benchmark = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(benchmark.getConnection())
                .thenReturn(connection);
        when(connection.getCatalog())
                .thenReturn("banking_system");
        DatabaseRoutingDataSource routingDataSource =
                new DatabaseRoutingDataSource(primary, benchmark);
        routingDataSource.afterPropertiesSet();

        assertThrows(IllegalStateException.class,
                routingDataSource::verifyBenchmarkDatabaseAvailable);
        verify(primary, never()).getConnection();
    }

    private Account account(Long accountId) {
        Account account = new Account();
        account.setAccountId(accountId);
        return account;
    }

    private static final class InspectableRoutingDataSource
            extends DatabaseRoutingDataSource {

        private InspectableRoutingDataSource(
                DataSource primaryDataSource,
                DataSource benchmarkDataSource) {
            super(primaryDataSource, benchmarkDataSource);
        }

        private Object currentLookupKey() {
            return determineCurrentLookupKey();
        }
    }
}
