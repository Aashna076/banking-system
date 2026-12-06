package com.banking.transaction.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestDatabaseSafetyInitializerTest {

    @Test
    void rejectsMainDatabaseBeforeTheContextStarts() {
        try (GenericApplicationContext context = contextWithDatabase(
                "jdbc:mysql://localhost:3306/banking_system")) {
            assertThrows(IllegalStateException.class,
                    () -> new TestDatabaseSafetyInitializer()
                            .initialize(context));
        }
    }

    @Test
    void acceptsOnlyTheDedicatedTestDatabase() {
        try (GenericApplicationContext context = contextWithDatabase(
                "jdbc:mysql://localhost:3306/banking_system_test")) {
            assertDoesNotThrow(() ->
                    new TestDatabaseSafetyInitializer().initialize(context));
        }
    }

    private GenericApplicationContext contextWithDatabase(String jdbcUrl) {
        GenericApplicationContext context = new GenericApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(
                new MapPropertySource(
                        "test-datasource",
                        Map.of("spring.datasource.url", jdbcUrl)));
        return context;
    }
}
