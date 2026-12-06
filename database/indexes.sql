
USE banking_system;

-- 1. Search accounts by customer ID
-- Used by customer account listings and the customer-to-account join in
-- transaction-history reports.
CREATE INDEX idx_accounts_customer
ON accounts(customer_id);

-- 2. Search transactions by sender account
-- Supports outgoing transaction history lookups by account.
CREATE INDEX idx_transactions_from_account
ON transactions(from_account_id);

-- 3. Search transactions by receiver account
-- Supports incoming transaction history lookups by account.
CREATE INDEX idx_transactions_to_account
ON transactions(to_account_id);

-- 4. Filter transactions by status and date
-- Supports status-filtered daily summaries and status/date reporting.
CREATE INDEX idx_transactions_status_date
ON transactions(status, created_at);

-- 5. Search audit logs by transaction ID
-- Supports audit details lookup for a transaction.
CREATE INDEX idx_audit_transaction
ON transaction_audit_logs(transaction_id);

-- 6. Search audit logs by account ID
-- Supports audit history lookup for an account.
CREATE INDEX idx_audit_account
ON transaction_audit_logs(account_id);
