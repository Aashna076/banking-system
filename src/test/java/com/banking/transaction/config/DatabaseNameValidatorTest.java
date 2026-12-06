package com.banking.transaction.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DatabaseNameValidatorTest {

    @Test
    void acceptsOnlyTheConfiguredTestDatabase() {
        assertDoesNotThrow(() -> DatabaseNameValidator.requireDatabase(
                "jdbc:mysql://localhost:3306/banking_system_test?useSSL=false",
                "banking_system_test",
                "Automated test datasource"));
    }

    @Test
    void rejectsMainDatabaseForAutomatedTests() {
        assertThrows(IllegalStateException.class,
                () -> DatabaseNameValidator.requireDatabase(
                        "jdbc:mysql://localhost:3306/banking_system",
                        "banking_system_test",
                        "Automated test datasource"));
    }

    @Test
    void rejectsDatabaseNamesThatOnlyHaveTheExpectedPrefix() {
        assertThrows(IllegalStateException.class,
                () -> DatabaseNameValidator.requireDatabase(
                        "jdbc:mysql://localhost:3306/banking_system_test_copy",
                        "banking_system_test",
                        "Automated test datasource"));
    }
}
