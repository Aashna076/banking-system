# Entity Relationship Diagrams

These diagrams represent the tables, columns, keys, and foreign-key
relationships defined in the corresponding SQL schemas. The primary and
benchmark schemas are separate databases.

## Primary database: `banking_system`

```mermaid
erDiagram
    CUSTOMERS ||--o{ ACCOUNTS : owns
    CUSTOMERS ||--o{ ACCOUNT_APPLICATIONS : submits
    CUSTOMERS o|--o| USERS : authenticates
    ACCOUNT_APPLICATIONS o|--o| ACCOUNTS : creates
    ACCOUNTS o|--o{ TRANSACTIONS : source
    ACCOUNTS o|--o{ TRANSACTIONS : destination
    TRANSACTIONS ||--o{ TRANSACTION_AUDIT_LOGS : records
    ACCOUNTS o|--o{ TRANSACTION_AUDIT_LOGS : audited_account
    TRANSACTIONS ||--o| FAILED_TRANSACTIONS : failure

    CUSTOMERS {
        bigint customer_id PK
        varchar first_name
        varchar last_name
        varchar email UK
        varchar phone
        enum status
        timestamp created_at
    }
    USERS {
        bigint user_id PK
        varchar email UK
        varchar password_hash
        enum role
        bigint customer_id FK "nullable, UK"
        boolean enabled
        timestamp created_at
    }
    ACCOUNT_APPLICATIONS {
        bigint application_id PK
        varchar application_reference UK "nullable"
        bigint customer_id FK
        enum account_type
        enum status
        varchar rejection_reason "nullable"
        datetime reviewed_at "nullable"
        datetime created_at
    }
    ACCOUNTS {
        bigint account_id PK
        bigint customer_id FK
        bigint application_id FK "nullable, UK"
        varchar account_number UK
        enum account_type
        decimal balance
        enum status
        timestamp created_at
    }
    TRANSACTIONS {
        bigint transaction_id PK
        varchar transaction_reference UK
        varchar idempotency_key UK "nullable"
        bigint from_account_id FK "nullable"
        bigint to_account_id FK "nullable"
        enum transaction_type
        decimal amount
        enum status
        varchar failure_reason "nullable"
        timestamp created_at
    }
    TRANSACTION_AUDIT_LOGS {
        bigint audit_id PK
        bigint transaction_id FK
        bigint account_id FK "nullable"
        varchar action
        enum result
        varchar reason "nullable"
        varchar thread_name "nullable"
        bigint duration_ms "nullable"
        timestamp created_at
    }
    FAILED_TRANSACTIONS {
        bigint failure_id PK
        bigint transaction_id FK "UK"
        varchar error_category
        varchar reason
        timestamp created_at
    }
```

`USERS.customer_id` is a nullable unique foreign key, so a customer may have
zero or one linked user, and a user may have no linked customer. Likewise,
`ACCOUNTS.application_id` is nullable and unique, so an application may create
zero or one account, and an account may have no linked application.
`FAILED_TRANSACTIONS.transaction_id` is non-null and unique: each failure row
references exactly one transaction, while a transaction may have zero or one
failure row. The two transaction-to-account relationships are distinct source
and destination references; both account IDs are nullable.

## Benchmark database: `banking_system_benchmark`

```mermaid
erDiagram
    CUSTOMERS ||--o{ ACCOUNTS : owns
    CUSTOMERS ||--o{ ACCOUNT_APPLICATIONS : submits
    ACCOUNT_APPLICATIONS o|--o| ACCOUNTS : creates
    ACCOUNTS o|--o{ TRANSACTIONS : source
    ACCOUNTS o|--o{ TRANSACTIONS : destination
    TRANSACTIONS ||--o{ TRANSACTION_AUDIT_LOGS : records
    ACCOUNTS o|--o{ TRANSACTION_AUDIT_LOGS : audited_account
    TRANSACTIONS ||--o| FAILED_TRANSACTIONS : failure
    ACCOUNTS ||--o| BENCHMARK_ACCOUNT_BALANCE_BASELINE : baseline

    CUSTOMERS {
        bigint customer_id PK
        varchar first_name
        varchar last_name
        varchar email UK
        varchar phone
        enum status
        timestamp created_at
    }
    ACCOUNT_APPLICATIONS {
        bigint application_id PK
        varchar application_reference UK "nullable"
        bigint customer_id FK
        enum account_type
        enum status
        varchar rejection_reason "nullable"
        datetime reviewed_at "nullable"
        datetime created_at
    }
    ACCOUNTS {
        bigint account_id PK
        bigint customer_id FK
        bigint application_id FK "nullable, UK"
        varchar account_number UK
        enum account_type
        decimal balance
        enum status
        timestamp created_at
    }
    TRANSACTIONS {
        bigint transaction_id PK
        varchar transaction_reference UK
        varchar idempotency_key UK "nullable"
        bigint from_account_id FK "nullable"
        bigint to_account_id FK "nullable"
        enum transaction_type
        decimal amount
        enum status
        varchar failure_reason "nullable"
        timestamp created_at
    }
    TRANSACTION_AUDIT_LOGS {
        bigint audit_id PK
        bigint transaction_id FK
        bigint account_id FK "nullable"
        varchar action
        enum result
        varchar reason "nullable"
        varchar thread_name "nullable"
        bigint duration_ms "nullable"
        timestamp created_at
    }
    FAILED_TRANSACTIONS {
        bigint failure_id PK
        bigint transaction_id FK "UK"
        varchar error_category
        varchar reason
        timestamp created_at
    }
    BENCHMARK_ACCOUNT_BALANCE_BASELINE {
        bigint account_id PK "FK"
        decimal balance
        timestamp captured_at
    }
    SIMULATION_BENCHMARK_RESULTS {
        bigint id PK
        varchar run_id UK
        bigint workload_seed
        int total_transactions
        int worker_threads
        bigint successful_transactions
        bigint failed_transactions
        bigint total_time_ms
        double transactions_per_second
        datetime created_at
    }
```

`SIMULATION_BENCHMARK_RESULTS` has no foreign keys and is independent of
fixture accounts. The benchmark schema intentionally has no `users` table.
