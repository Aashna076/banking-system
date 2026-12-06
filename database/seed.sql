USE banking_system;

-- Sample Customers (idempotent inserts; never overwrites existing records)
INSERT INTO customers (first_name, last_name, email, phone)
SELECT sample.first_name, sample.last_name, sample.email, sample.phone
FROM (
    SELECT 'Rahul' AS first_name, 'Sharma' AS last_name, 'rahul@example.com' AS email, '9876543210' AS phone
    UNION ALL
    SELECT 'Priya', 'Verma', 'priya@example.com', '9876543211'
    UNION ALL
    SELECT 'Amit', 'Kumar', 'amit@example.com', '9876543212'
    UNION ALL
    SELECT 'Neha', 'Gupta', 'neha@example.com', '9876543213'
    UNION ALL
    SELECT 'Rohit', 'Singh', 'rohit@example.com', '9876543214'
) AS sample
WHERE NOT EXISTS (
    SELECT 1
    FROM customers c
    WHERE c.email = sample.email
);

-- Sample Bank Accounts (resolved by customer email; never overwrites existing records)
INSERT INTO accounts (customer_id, account_number, account_type, balance)
SELECT c.customer_id, sample.account_number, sample.account_type, sample.balance
FROM (
    SELECT 'rahul@example.com' AS email, 'BANK100001' AS account_number, 'SAVINGS' AS account_type, 10000.00 AS balance
    UNION ALL
    SELECT 'rahul@example.com', 'BANK100002', 'CURRENT', 25000.00
    UNION ALL
    SELECT 'priya@example.com', 'BANK100003', 'SAVINGS', 15000.00
    UNION ALL
    SELECT 'amit@example.com', 'BANK100004', 'SAVINGS', 20000.00
    UNION ALL
    SELECT 'neha@example.com', 'BANK100005', 'SAVINGS', 5000.00
    UNION ALL
    SELECT 'rohit@example.com', 'BANK100006', 'CURRENT', 30000.00
) AS sample
JOIN customers c
    ON c.email = sample.email
WHERE NOT EXISTS (
    SELECT 1
    FROM accounts a
    WHERE a.account_number = sample.account_number
);
