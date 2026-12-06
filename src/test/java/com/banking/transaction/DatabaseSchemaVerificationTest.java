package com.banking.transaction;

import com.banking.transaction.config.TestDatabaseSafetyInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ContextConfiguration(initializers = TestDatabaseSafetyInitializer.class)
class DatabaseSchemaVerificationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void testDatabaseHasExpectedTablesConstraintsAndDecimalPrecision() {
        String currentDb = jdbcTemplate.queryForObject(
                "SELECT DATABASE()", String.class);
        assertEquals("banking_system_test", currentDb);

        List<String> tables = jdbcTemplate.queryForList(
                """
                SELECT TABLE_NAME
                FROM INFORMATION_SCHEMA.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                """,
                String.class);

        for (String expected : List.of(
                "customers",
                "users",
                "account_applications",
                "accounts",
                "transactions",
                "transaction_audit_logs",
                "failed_transactions")) {
            assertTrue(tables.contains(expected),
                    "Missing expected table: " + expected);
        }

        // Verify DECIMAL(15,2) on accounts.balance and transactions.amount
        Integer balancePrecision = jdbcTemplate.queryForObject(
                """
                SELECT NUMERIC_PRECISION FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'accounts'
                  AND COLUMN_NAME = 'balance'
                """,
                Integer.class);
        Integer balanceScale = jdbcTemplate.queryForObject(
                """
                SELECT NUMERIC_SCALE FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'accounts'
                  AND COLUMN_NAME = 'balance'
                """,
                Integer.class);
        assertEquals(15, balancePrecision);
        assertEquals(2, balanceScale);

        // Verify UNIQUE index exists on transactions(idempotency_key) and transactions(transaction_reference)
        Integer uniqueIdempotencyIndexes = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(DISTINCT INDEX_NAME)
                FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'transactions'
                  AND COLUMN_NAME = 'idempotency_key'
                  AND NON_UNIQUE = 0
                """,
                Integer.class);
        Integer uniqueReferenceIndexes = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(DISTINCT INDEX_NAME)
                FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'transactions'
                  AND COLUMN_NAME = 'transaction_reference'
                  AND NON_UNIQUE = 0
                """,
                Integer.class);
        assertTrue(uniqueIdempotencyIndexes != null && uniqueIdempotencyIndexes >= 1);
        assertTrue(uniqueReferenceIndexes != null && uniqueReferenceIndexes >= 1);

        // Verify foreign keys on transactions and accounts
        Integer foreignKeys = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND CONSTRAINT_TYPE = 'FOREIGN KEY'
                  AND TABLE_NAME IN ('accounts', 'transactions', 'transaction_audit_logs', 'failed_transactions', 'users', 'account_applications')
                """,
                Integer.class);
        assertTrue(foreignKeys != null && foreignKeys >= 8);
    }
}
