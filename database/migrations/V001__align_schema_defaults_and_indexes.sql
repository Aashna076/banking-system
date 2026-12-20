-- Safe, idempotent migration V001 for existing banking_system installations.
-- Aligns timestamp defaults on users and account_applications and ensures
-- required query indexes exist without dropping tables or modifying rows.
USE banking_system;

DROP PROCEDURE IF EXISTS apply_v001_migration;

DELIMITER $$

CREATE PROCEDURE apply_v001_migration()
BEGIN
    DECLARE v_users_default VARCHAR(64);
    DECLARE v_apps_default VARCHAR(64);

    IF DATABASE() IS NULL OR DATABASE() <> 'banking_system' THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Select banking_system before running V001 migration';
    END IF;

    -- 1. Ensure users.created_at has a current-timestamp default if missing
    SELECT COLUMN_DEFAULT
    INTO v_users_default
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'users'
      AND COLUMN_NAME = 'created_at';

    IF v_users_default IS NULL THEN
        ALTER TABLE users
            MODIFY COLUMN created_at DATETIME(6) NULL DEFAULT CURRENT_TIMESTAMP(6);
    END IF;

    -- 2. Ensure account_applications.created_at has a current-timestamp default if missing
    SELECT COLUMN_DEFAULT
    INTO v_apps_default
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'account_applications'
      AND COLUMN_NAME = 'created_at';

    IF v_apps_default IS NULL THEN
        ALTER TABLE account_applications
            MODIFY COLUMN created_at DATETIME(6) NULL DEFAULT CURRENT_TIMESTAMP(6);
    END IF;
END$$

DELIMITER ;

CALL apply_v001_migration();
DROP PROCEDURE IF EXISTS apply_v001_migration;

-- 3. Ensure all required secondary query indexes exist (idempotent)
DROP PROCEDURE IF EXISTS ensure_v001_index;

DELIMITER $$

CREATE PROCEDURE ensure_v001_index(
    IN p_table_name VARCHAR(64),
    IN p_index_name VARCHAR(64),
    IN p_index_columns VARCHAR(255)
)
BEGIN
    DECLARE v_index_exists INT DEFAULT 0;

    SELECT COUNT(*)
    INTO v_index_exists
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = p_table_name
      AND INDEX_NAME = p_index_name;

    IF v_index_exists = 0 THEN
        SET @create_index_sql = CONCAT(
            'CREATE INDEX `', p_index_name, '` ON `', p_table_name, '` (', p_index_columns, ')'
        );
        PREPARE stmt FROM @create_index_sql;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$

DELIMITER ;

CALL ensure_v001_index('accounts', 'idx_accounts_customer', 'customer_id');
CALL ensure_v001_index('transactions', 'idx_transactions_from_account', 'from_account_id');
CALL ensure_v001_index('transactions', 'idx_transactions_to_account', 'to_account_id');
CALL ensure_v001_index('transactions', 'idx_transactions_status_date', 'status, created_at');
CALL ensure_v001_index('transaction_audit_logs', 'idx_audit_transaction', 'transaction_id');
CALL ensure_v001_index('transaction_audit_logs', 'idx_audit_account', 'account_id');

DROP PROCEDURE IF EXISTS ensure_v001_index;
