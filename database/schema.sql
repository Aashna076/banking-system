
USE banking_system;

-- 1. Customers Table
CREATE TABLE IF NOT EXISTS customers (
    customer_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    first_name VARCHAR(50) NOT NULL,
    last_name VARCHAR(50) NOT NULL,
    email VARCHAR(100) NOT NULL UNIQUE,
    phone VARCHAR(15) NOT NULL,
    status ENUM('ACTIVE', 'INACTIVE') NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 2. Accounts Table
CREATE TABLE IF NOT EXISTS accounts (
    account_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT NOT NULL,
    account_number VARCHAR(20) NOT NULL UNIQUE,
    account_type ENUM('SAVINGS', 'CURRENT') NOT NULL,
    balance DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    status ENUM('ACTIVE', 'INACTIVE', 'FROZEN') NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_accounts_customer
        FOREIGN KEY (customer_id)
        REFERENCES customers(customer_id),

    CONSTRAINT chk_account_balance
        CHECK (balance >= 0)
);

-- 3. Transactions Table
CREATE TABLE IF NOT EXISTS transactions (
    transaction_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    transaction_reference VARCHAR(50) NOT NULL UNIQUE,
    from_account_id BIGINT NULL,
    to_account_id BIGINT NULL,
    transaction_type ENUM('DEPOSIT', 'WITHDRAWAL', 'TRANSFER') NOT NULL,
    amount DECIMAL(15,2) NOT NULL,
    status ENUM('PENDING', 'SUCCESS', 'FAILED', 'REJECTED')
        NOT NULL DEFAULT 'PENDING',
    failure_reason VARCHAR(255),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_transaction_from_account
        FOREIGN KEY (from_account_id)
        REFERENCES accounts(account_id),

    CONSTRAINT fk_transaction_to_account
        FOREIGN KEY (to_account_id)
        REFERENCES accounts(account_id),

    CONSTRAINT chk_transaction_amount
        CHECK (amount > 0)
);

-- 4. Transaction Audit Logs Table
CREATE TABLE IF NOT EXISTS transaction_audit_logs (
    audit_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    transaction_id BIGINT NOT NULL,
    account_id BIGINT NULL,
    action VARCHAR(50) NOT NULL,
    result ENUM('SUCCESS', 'FAILED', 'REJECTED') NOT NULL,
    reason VARCHAR(255),
    thread_name VARCHAR(100),
    duration_ms BIGINT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_audit_transaction
        FOREIGN KEY (transaction_id)
        REFERENCES transactions(transaction_id),

    CONSTRAINT fk_audit_account
        FOREIGN KEY (account_id)
        REFERENCES accounts(account_id)
);

-- 5. Failed Transactions Table
CREATE TABLE IF NOT EXISTS failed_transactions (
    failure_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    transaction_id BIGINT NOT NULL UNIQUE,
    error_category VARCHAR(100) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_failed_transaction
        FOREIGN KEY (transaction_id)
        REFERENCES transactions(transaction_id)
);


-- 6. Benchmark Account Balance Baseline Table
CREATE TABLE IF NOT EXISTS benchmark_account_balance_baseline (
    account_id BIGINT NOT NULL PRIMARY KEY,
    balance DECIMAL(15,2) NOT NULL,
    captured_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_benchmark_baseline_account
        FOREIGN KEY (account_id)
        REFERENCES accounts(account_id),

    CONSTRAINT chk_benchmark_baseline_balance
        CHECK (balance >= 0)
);


-- 7. Simulation Benchmark Results Table
CREATE TABLE IF NOT EXISTS simulation_benchmark_results (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    run_id VARCHAR(36) NOT NULL,
    workload_seed BIGINT NOT NULL,
    total_transactions INT NOT NULL,
    worker_threads INT NOT NULL,
    successful_transactions BIGINT NOT NULL,
    failed_transactions BIGINT NOT NULL,
    total_time_ms BIGINT NOT NULL,
    transactions_per_second DOUBLE NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_simulation_benchmark_run_id
        UNIQUE (run_id),

    CONSTRAINT chk_benchmark_total_transactions
        CHECK (total_transactions > 0),

    CONSTRAINT chk_benchmark_worker_threads
        CHECK (worker_threads > 0),

    CONSTRAINT chk_benchmark_transaction_counts
        CHECK (
            successful_transactions + failed_transactions
            = total_transactions
        )
);

