package com.banking.transaction.config;

import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

public class DatabaseRoutingDataSource extends AbstractRoutingDataSource {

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
        setLenientFallback(false);
    }

    @Override
    protected Object determineCurrentLookupKey() {
        return DatabaseRouteContext.isBenchmarkDatabaseActive()
                ? DatabaseRouteContext.BENCHMARK_ROUTE_KEY
                : null;
    }

    public void verifyBenchmarkDatabaseAvailable() {
        if (benchmarkDataSource == null) {
            throw new IllegalStateException(
                    "Benchmark database is not configured. Set "
                            + "DB_BENCHMARK_URL to a database named "
                            + BENCHMARK_DATABASE + ".");
        }

        try (Connection connection = benchmarkDataSource.getConnection()) {
            String connectedDatabase = connection.getCatalog();
            if (!BENCHMARK_DATABASE.equals(connectedDatabase)) {
                throw new IllegalStateException(
                        "Benchmark datasource connected to '"
                                + connectedDatabase + "', not "
                                + BENCHMARK_DATABASE + ".");
            }
        } catch (SQLException exception) {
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
