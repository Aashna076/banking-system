USE banking_system;

DROP PROCEDURE IF EXISTS ensure_index_if_missing;

DELIMITER $$

CREATE PROCEDURE ensure_index_if_missing(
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

-- 1. Search accounts by customer ID
-- Used by customer account listings and the customer-to-account join in
-- transaction-history reports.
CALL ensure_index_if_missing('accounts', 'idx_accounts_customer', 'customer_id');

-- 2. Search transactions by sender account
-- Supports outgoing transaction history lookups by account.
CALL ensure_index_if_missing('transactions', 'idx_transactions_from_account', 'from_account_id');

-- 3. Search transactions by receiver account
-- Supports incoming transaction history lookups by account.
CALL ensure_index_if_missing('transactions', 'idx_transactions_to_account', 'to_account_id');

-- 4. Filter transactions by status and date
-- Supports status-filtered daily summaries and status/date reporting.
CALL ensure_index_if_missing('transactions', 'idx_transactions_status_date', 'status, created_at');

-- 5. Search audit logs by transaction ID
-- Supports audit details lookup for a transaction.
CALL ensure_index_if_missing('transaction_audit_logs', 'idx_audit_transaction', 'transaction_id');

-- 6. Search audit logs by account ID
-- Supports audit history lookup for an account.
CALL ensure_index_if_missing('transaction_audit_logs', 'idx_audit_account', 'account_id');

DROP PROCEDURE IF EXISTS ensure_index_if_missing;
