package com.banking.transaction.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.core.env.Environment;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DatabaseRoutingConfigurationTest {

    @Test
    void requiresExplicitBenchmarkCredentialsWithoutUsingPrimaryValues() {
        DataSourceProperties primaryProperties = new DataSourceProperties();
        primaryProperties.setUrl(
                "jdbc:mysql://localhost:3306/banking_system");
        primaryProperties.setUsername("primary-user");
        primaryProperties.setPassword("primary-password");

        Environment environment = mock(Environment.class);
        when(environment.getProperty("app.benchmark.datasource.url"))
                .thenReturn(
                        "jdbc:mysql://localhost:3306/banking_system_benchmark");
        when(environment.getProperty(
                "app.benchmark.datasource.username", ""))
                .thenReturn("");
        when(environment.getProperty(
                "app.benchmark.datasource.password", ""))
                .thenReturn("");

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> new DatabaseRoutingConfiguration()
                        .dataSource(primaryProperties, environment));

        assertTrue(exception.getMessage().contains(
                "Primary database credentials are never reused"));
    }
}
