package com.banking.transaction.config;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

public class TestDatabaseSafetyInitializer
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        DatabaseNameValidator.requireDatabase(
                applicationContext.getEnvironment()
                        .getProperty("spring.datasource.url"),
                "banking_system_test",
                "Automated test datasource");
    }
}
