-- Run the entire file in MySQL Workbench after benchmark-schema.sql.
-- Disable "Stop on Error" so the final DROP PROCEDURE cleanup runs after
-- the procedure rolls back and re-raises a failed precondition or SQL error.
USE banking_system_benchmark;

DROP PROCEDURE IF EXISTS seed_benchmark_fixture;

DELIMITER $$

CREATE PROCEDURE seed_benchmark_fixture()
BEGIN
    DECLARE v_transaction_started BOOLEAN DEFAULT FALSE;
    DECLARE v_preconditions_ok BOOLEAN DEFAULT FALSE;
    DECLARE v_customer_count INT DEFAULT 0;
    DECLARE v_total_account_count INT DEFAULT 0;
    DECLARE v_fixture_account_count INT DEFAULT 0;
    DECLARE v_total_baseline_count INT DEFAULT 0;
    DECLARE v_fixture_baseline_count INT DEFAULT 0;
    DECLARE v_missing_baseline_count INT DEFAULT 0;
    DECLARE v_orphan_baseline_count INT DEFAULT 0;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        IF v_transaction_started THEN
            ROLLBACK;
            SET v_transaction_started = FALSE;
        END IF;
        RESIGNAL;
    END;

    IF DATABASE() IS NULL
       OR DATABASE() <> 'banking_system_benchmark' THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Select banking_system_benchmark before running this fixture';
    END IF;

    -- Missing fixture rows are allowed here; conflicting rows are not.
    -- Current account balances must still equal the fixture's starting value.
    SELECT
        NOT EXISTS (
            SELECT 1
            FROM customers c
            WHERE c.email = 'benchmark-customer@example.test'
              AND NOT (
                  c.first_name <=> 'Benchmark'
                  AND c.last_name <=> 'Customer'
                  AND c.phone <=> '5550101000'
                  AND c.status <=> 'ACTIVE'
              )
        )
        AND NOT EXISTS (
            SELECT 1
            FROM accounts a
            LEFT JOIN customers c ON c.customer_id = a.customer_id
            WHERE a.account_number IN ('BENCH000001', 'BENCH000002')
              AND NOT (
                  c.email <=> 'benchmark-customer@example.test'
                  AND a.account_type <=> 'SAVINGS'
                  AND a.status <=> 'ACTIVE'
                  AND a.application_id IS NULL
                  AND a.balance <=> 10000.00
              )
        )
        AND NOT EXISTS (
            SELECT 1
            FROM accounts a
            WHERE a.account_number NOT IN ('BENCH000001', 'BENCH000002')
        )
        AND NOT EXISTS (
            SELECT 1
            FROM benchmark_account_balance_baseline b
            LEFT JOIN accounts a ON a.account_id = b.account_id
            WHERE a.account_id IS NULL
               OR a.account_number NOT IN ('BENCH000001', 'BENCH000002')
               OR b.balance <> 10000.00
        )
    INTO v_preconditions_ok;

    IF v_preconditions_ok IS NULL OR v_preconditions_ok <> TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Benchmark fixture preconditions failed; no fixture inserts were run';
    END IF;

    START TRANSACTION;
    SET v_transaction_started = TRUE;

    -- Recheck after opening the transaction so a change between preflight
    -- and transaction start also aborts before any insert.
    SELECT
        NOT EXISTS (
            SELECT 1
            FROM customers c
            WHERE c.email = 'benchmark-customer@example.test'
              AND NOT (
                  c.first_name <=> 'Benchmark'
                  AND c.last_name <=> 'Customer'
                  AND c.phone <=> '5550101000'
                  AND c.status <=> 'ACTIVE'
              )
        )
        AND NOT EXISTS (
            SELECT 1
            FROM accounts a
            LEFT JOIN customers c ON c.customer_id = a.customer_id
            WHERE a.account_number IN ('BENCH000001', 'BENCH000002')
              AND NOT (
                  c.email <=> 'benchmark-customer@example.test'
                  AND a.account_type <=> 'SAVINGS'
                  AND a.status <=> 'ACTIVE'
                  AND a.application_id IS NULL
                  AND a.balance <=> 10000.00
              )
        )
        AND NOT EXISTS (
            SELECT 1
            FROM accounts a
            WHERE a.account_number NOT IN ('BENCH000001', 'BENCH000002')
        )
        AND NOT EXISTS (
            SELECT 1
            FROM benchmark_account_balance_baseline b
            LEFT JOIN accounts a ON a.account_id = b.account_id
            WHERE a.account_id IS NULL
               OR a.account_number NOT IN ('BENCH000001', 'BENCH000002')
               OR b.balance <> 10000.00
        )
    INTO v_preconditions_ok;

    IF v_preconditions_ok IS NULL OR v_preconditions_ok <> TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Benchmark fixture preconditions changed; transaction rolled back';
    END IF;

    INSERT INTO customers
        (first_name, last_name, email, phone, status)
    SELECT 'Benchmark', 'Customer', 'benchmark-customer@example.test',
           '5550101000', 'ACTIVE'
    FROM DUAL
    WHERE NOT EXISTS (
        SELECT 1
        FROM customers
        WHERE email = 'benchmark-customer@example.test'
    );

    INSERT INTO accounts
        (customer_id, account_number, account_type, balance, status)
    SELECT c.customer_id, fixture.account_number, 'SAVINGS',
           10000.00, 'ACTIVE'
    FROM customers c
    CROSS JOIN (
        SELECT 'BENCH000001' AS account_number
        UNION ALL
        SELECT 'BENCH000002'
    ) fixture
    WHERE c.email = 'benchmark-customer@example.test'
      AND NOT EXISTS (
          SELECT 1
          FROM accounts a
          WHERE a.account_number = fixture.account_number
      );

    -- Baselines use the fixed fixture value, never the current balance.
    INSERT INTO benchmark_account_balance_baseline (account_id, balance)
    SELECT a.account_id, 10000.00
    FROM accounts a
    WHERE a.account_number IN ('BENCH000001', 'BENCH000002')
      AND NOT EXISTS (
          SELECT 1
          FROM benchmark_account_balance_baseline b
          WHERE b.account_id = a.account_id
      );

    SELECT COUNT(*)
    INTO v_customer_count
    FROM customers c
    WHERE c.email = 'benchmark-customer@example.test'
      AND c.first_name = 'Benchmark'
      AND c.last_name = 'Customer'
      AND c.phone = '5550101000'
      AND c.status = 'ACTIVE';

    SELECT COUNT(*)
    INTO v_total_account_count
    FROM accounts;

    SELECT COUNT(*)
    INTO v_fixture_account_count
    FROM accounts a
    JOIN customers c ON c.customer_id = a.customer_id
    WHERE a.account_number IN ('BENCH000001', 'BENCH000002')
      AND c.email = 'benchmark-customer@example.test'
      AND a.account_type = 'SAVINGS'
      AND a.status = 'ACTIVE'
      AND a.application_id IS NULL
      AND a.balance = 10000.00;

    SELECT COUNT(*)
    INTO v_total_baseline_count
    FROM benchmark_account_balance_baseline;

    SELECT COUNT(*)
    INTO v_fixture_baseline_count
    FROM benchmark_account_balance_baseline b
    JOIN accounts a ON a.account_id = b.account_id
    WHERE a.account_number IN ('BENCH000001', 'BENCH000002')
      AND b.balance = 10000.00;

    SELECT COUNT(*)
    INTO v_missing_baseline_count
    FROM accounts a
    LEFT JOIN benchmark_account_balance_baseline b
           ON b.account_id = a.account_id
    WHERE b.account_id IS NULL;

    SELECT COUNT(*)
    INTO v_orphan_baseline_count
    FROM benchmark_account_balance_baseline b
    LEFT JOIN accounts a ON a.account_id = b.account_id
    WHERE a.account_id IS NULL;

    IF v_customer_count <> 1
       OR v_total_account_count <> 2
       OR v_fixture_account_count <> 2
       OR v_total_baseline_count <> 2
       OR v_fixture_baseline_count <> 2
       OR v_missing_baseline_count <> 0
       OR v_orphan_baseline_count <> 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Benchmark fixture postconditions failed; transaction rolled back';
    END IF;

    COMMIT;
    SET v_transaction_started = FALSE;
END$$

CALL seed_benchmark_fixture()$$

DROP PROCEDURE IF EXISTS seed_benchmark_fixture$$

DELIMITER ;
