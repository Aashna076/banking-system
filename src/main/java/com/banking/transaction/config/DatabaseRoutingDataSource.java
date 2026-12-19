package com.banking.transaction.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

/**
 * Routes all ordinary OLTP, security, and reporting traffic to the primary
 * {@code banking_system} pool, switching to {@code banking_system_benchmark}
 * only when {@link DatabaseRouteContext} marks the current thread for benchmark execution.
 */
public class DatabaseRoutingDataSource extends AbstractRoutingDataSource {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(DatabaseRoutingDataSource.class);

    public static final String BENCHMARK_DATABASE =
            "banking_system_benchmark";

    private final DataSource primaryDataSource;
    private final DataSource benchmarkDataSource;

    public DatabaseRoutingDataSource(
            DataSource primaryDataSource,
            DataSource benchmarkDataSource) {

        this.primaryDataSource = primaryDataSource;
        this.benchmarkDataSource = benchmarkDataSource;

        Map<Object, Object> targets = new HashMap<>();
        if (benchmarkDataSource != null) {
            targets.put(
                    DatabaseRouteContext.BENCHMARK_ROUTE_KEY,
                    benchmarkDataSource);
        }

        setTargetDataSources(targets);
        setDefaultTargetDataSource(primaryDataSource);
        // Fail closed instead of silently falling back to the primary pool if
        // benchmark routing is requested without an explicit benchmark target.
        setLenientFallback(false);
    }

    @Override
    protected Object determineCurrentLookupKey() {
        return DatabaseRouteContext.isBenchmarkDatabaseActive()
                ? DatabaseRouteContext.BENCHMARK_ROUTE_KEY
                : null;
    }

    /**
     * Verifies that the dedicated benchmark pool is configured and resolves
     * strictly to {@code banking_system_benchmark} before any benchmark reset or workload.
     */
    public void verifyBenchmarkDatabaseAvailable() {
        if (benchmarkDataSource == null) {
            LOGGER.warn(
                    "operation=BENCHMARK_DB_VERIFY result=FAILED reason=benchmark_datasource_unconfigured");
            throw new IllegalStateException(
                    "Benchmark database is not configured. Set "
                            + "DB_BENCHMARK_URL to a database named "
                            + BENCHMARK_DATABASE + ".");
        }

        try (Connection connection = benchmarkDataSource.getConnection()) {
            String connectedDatabase = connection.getCatalog();
            if (!BENCHMARK_DATABASE.equals(connectedDatabase)) {
                LOGGER.error(
                        "operation=BENCHMARK_DB_VERIFY expectedCatalog={} actualCatalog={} result=FAILED",
                        BENCHMARK_DATABASE,
                        connectedDatabase);
                throw new IllegalStateException(
                        "Benchmark datasource connected to '"
                                + connectedDatabase + "', not "
                                + BENCHMARK_DATABASE + ".");
            }
        } catch (SQLException exception) {
            LOGGER.error(
                    "operation=BENCHMARK_DB_VERIFY catalog={} result=FAILED reason=connection_error",
                    BENCHMARK_DATABASE,
                    exception);
            throw new IllegalStateException(
                    "Benchmark database " + BENCHMARK_DATABASE
                            + " is unavailable. The benchmark was not run.",
                    exception);
        }
    }

    public void close() {
        closeDataSource(benchmarkDataSource);
        closeDataSource(primaryDataSource);
    }

    private static void closeDataSource(DataSource dataSource) {
        if (dataSource instanceof AutoCloseable closeable) {
            closeQuietly(closeable);
        }
    }

    private static void closeQuietly(AutoCloseable closeable) {
        try {
            closeable.close();
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Could not close a database connection pool.", exception);
        }
    }
}
