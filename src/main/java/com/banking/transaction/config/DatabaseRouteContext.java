package com.banking.transaction.config;

public final class DatabaseRouteContext {

    public static final String BENCHMARK_ROUTE_KEY = "BENCHMARK";

    private static final ThreadLocal<Route> CURRENT_ROUTE = new ThreadLocal<>();

    private DatabaseRouteContext() {
    }

    public static Scope useBenchmarkDatabase() {
        Route previous = CURRENT_ROUTE.get();
        CURRENT_ROUTE.set(Route.BENCHMARK);
        return () -> restore(previous);
    }

    public static boolean isBenchmarkDatabaseActive() {
        return CURRENT_ROUTE.get() == Route.BENCHMARK;
    }

    private static void restore(Route previous) {
        if (previous == null) {
            CURRENT_ROUTE.remove();
        } else {
            CURRENT_ROUTE.set(previous);
        }
    }

    private enum Route {
        BENCHMARK
    }

    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
