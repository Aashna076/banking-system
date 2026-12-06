package com.banking.transaction.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PrimaryDatabaseSafetyInitializerTest {

    @Test
    void acceptsOnlyThePrimaryDatabase() {
        try (GenericApplicationContext context = contextWithDatabase(
                "jdbc:mysql://localhost:3306/banking_system")) {
            assertDoesNotThrow(() ->
                    new PrimaryDatabaseSafetyInitializer().initialize(context));
        }
    }

    @Test
    void rejectsTestAndBenchmarkDatabases() {
        try (GenericApplicationContext testContext = contextWithDatabase(
                "jdbc:mysql://localhost:3306/banking_system_test");
             GenericApplicationContext benchmarkContext = contextWithDatabase(
                     "jdbc:mysql://localhost:3306/banking_system_benchmark")) {
            assertThrows(IllegalStateException.class,
                    () -> new PrimaryDatabaseSafetyInitializer()
                            .initialize(testContext));
            assertThrows(IllegalStateException.class,
                    () -> new PrimaryDatabaseSafetyInitializer()
                            .initialize(benchmarkContext));
        }
    }

    private GenericApplicationContext contextWithDatabase(String jdbcUrl) {
        GenericApplicationContext context = new GenericApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(
                new MapPropertySource(
                        "primary-datasource",
                        Map.of("spring.datasource.url", jdbcUrl)));
        return context;
    }
}
