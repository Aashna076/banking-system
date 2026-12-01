
USE banking_system;

-- =====================================================
-- REPORT 1: TOP 10 ACCOUNTS BY TRANSACTION VOLUME
-- Counts successful transactions for sender and receiver.
-- =====================================================

SELECT
    account_id,
    COUNT(*) AS total_transactions,
    SUM(amount) AS total_transaction_amount
FROM (
    SELECT
        from_account_id AS account_id,
        amount
    FROM transactions
    WHERE from_account_id IS NOT NULL
      AND status = 'SUCCESS'

    UNION ALL

    SELECT
        to_account_id AS account_id,
        amount
    FROM transactions
    WHERE to_account_id IS NOT NULL
      AND status = 'SUCCESS'
) AS account_transactions
GROUP BY account_id
ORDER BY total_transactions DESC
LIMIT 10;


-- =====================================================
-- REPORT 2A: FAILED TRANSACTIONS GROUPED BY REASON
-- Shows individual failure reasons and their counts.
-- =====================================================

SELECT
    ft.error_category,
    COALESCE(t.failure_reason, ft.reason, 'Not specified')
        AS failure_reason,
    COUNT(*) AS total_failed_transactions
FROM failed_transactions ft
JOIN transactions t
    ON ft.transaction_id = t.transaction_id
GROUP BY
    ft.error_category,
    t.failure_reason,
    ft.reason
ORDER BY total_failed_transactions DESC;


-- =====================================================
-- REPORT 2B: FAILED TRANSACTIONS SUMMARY BY CATEGORY
-- Provides total failures for each error category.
-- =====================================================

SELECT
    error_category,
    COUNT(*) AS total_failed_transactions
FROM failed_transactions
GROUP BY error_category
ORDER BY total_failed_transactions DESC;


-- =====================================================
-- REPORT 3: DAILY TRANSACTION AMOUNT BY TYPE
-- Shows successful transaction count and amount per day.
-- =====================================================

SELECT
    DATE(created_at) AS transaction_date,
    transaction_type,
    COUNT(*) AS total_transactions,
    SUM(amount) AS total_amount
FROM transactions
WHERE status = 'SUCCESS'
GROUP BY
    DATE(created_at),
    transaction_type
ORDER BY
    transaction_date,
    transaction_type;


-- =====================================================
-- REPORT 4: ACCOUNTS WITH MORE THAN N TRANSACTIONS
-- Change the parameter below as required.
-- Example: 5 means more than 5 transactions.
-- Counts both sender and receiver participation.
-- =====================================================

SET @min_transactions = 5;

SELECT
    a.account_id,
    a.account_number,
    a.customer_id,
    COUNT(*) AS total_transactions
FROM accounts a
JOIN (
    SELECT from_account_id AS account_id
    FROM transactions
    WHERE from_account_id IS NOT NULL

    UNION ALL

    SELECT to_account_id AS account_id
    FROM transactions
    WHERE to_account_id IS NOT NULL
) AS account_transactions
    ON a.account_id = account_transactions.account_id
GROUP BY
    a.account_id,
    a.account_number,
    a.customer_id
HAVING COUNT(*) > @min_transactions
ORDER BY total_transactions DESC;


-- =====================================================
-- REPORT 5: COMPLETE TRANSACTION HISTORY FOR A CUSTOMER
-- Change customer ID to view another customer's history.
-- Includes transactions where customer is sender
-- or receiver, including failed and rejected records.
-- =====================================================

SET @customer_id = 1;

SELECT DISTINCT
    c.customer_id,
    c.first_name,
    c.last_name,
    t.transaction_id,
    t.transaction_reference,
    t.transaction_type,
    t.from_account_id,
    t.to_account_id,
    t.amount,
    t.status,
    t.failure_reason,
    t.created_at
FROM customers c
JOIN accounts a
    ON c.customer_id = a.customer_id
JOIN transactions t
    ON t.from_account_id = a.account_id
    OR t.to_account_id = a.account_id
WHERE c.customer_id = @customer_id
ORDER BY t.created_at DESC;
