# Entity Relationship Diagrams

The diagrams reflect the JPA entities and the supplied SQL schemas. The primary
schema and benchmark schema are distinct databases. Benchmark results are
independent history records and intentionally have no account foreign key.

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
    TRANSACTIONS ||--o| FAILED_TRANSACTIONS : details

    CUSTOMERS {
        bigint customer_id PK
        varchar email UK
        varchar status
    }
    USERS {
        bigint user_id PK
        varchar email UK
        bigint customer_id FK
        varchar password_hash
        varchar role
        boolean enabled
    }
    ACCOUNT_APPLICATIONS {
        bigint application_id PK
        varchar application_reference UK
        bigint customer_id FK
        varchar account_type
        varchar status
    }
    ACCOUNTS {
        bigint account_id PK
        bigint customer_id FK
        bigint application_id FK
        varchar account_number UK
        decimal balance
        varchar status
    }
    TRANSACTIONS {
        bigint transaction_id PK
        varchar transaction_reference UK
        varchar idempotency_key UK
        bigint from_account_id FK
        bigint to_account_id FK
        decimal amount
        varchar status
    }
    TRANSACTION_AUDIT_LOGS {
        bigint audit_id PK
        bigint transaction_id FK
        bigint account_id FK
        varchar result
        bigint duration_ms
    }
    FAILED_TRANSACTIONS {
        bigint failure_id PK
        bigint transaction_id FK
        varchar error_category
    }
```

## Benchmark database: `banking_system_benchmark`

```mermaid
erDiagram
    CUSTOMERS ||--o{ ACCOUNTS : owns
    CUSTOMERS ||--o{ ACCOUNT_APPLICATIONS : submits
    ACCOUNT_APPLICATIONS o|--o| ACCOUNTS : creates
    ACCOUNTS o|--o{ TRANSACTIONS : source
    ACCOUNTS o|--o{ TRANSACTIONS : destination
    TRANSACTIONS ||--o{ TRANSACTION_AUDIT_LOGS : records
    TRANSACTIONS ||--o| FAILED_TRANSACTIONS : details
    ACCOUNTS ||--o| BENCHMARK_ACCOUNT_BALANCE_BASELINE : baseline

    CUSTOMERS {
        bigint customer_id PK
        varchar email UK
    }
    ACCOUNT_APPLICATIONS {
        bigint application_id PK
        varchar application_reference UK
        bigint customer_id FK
    }
    ACCOUNTS {
        bigint account_id PK
        bigint customer_id FK
        bigint application_id FK
        varchar account_number UK
        decimal balance
    }
    TRANSACTIONS {
        bigint transaction_id PK
        varchar transaction_reference UK
        varchar idempotency_key UK
        bigint from_account_id FK
        bigint to_account_id FK
        decimal amount
        varchar status
    }
    TRANSACTION_AUDIT_LOGS {
        bigint audit_id PK
        bigint transaction_id FK
        bigint account_id FK
        bigint duration_ms
    }
    FAILED_TRANSACTIONS {
        bigint failure_id PK
        bigint transaction_id FK
        varchar error_category
    }
    BENCHMARK_ACCOUNT_BALANCE_BASELINE {
        bigint account_id PK
        decimal balance
    }
    SIMULATION_BENCHMARK_RESULTS {
        bigint id PK
        varchar run_id UK
        int total_transactions
        int worker_threads
        bigint successful_transactions
        bigint failed_transactions
    }
```

The benchmark schema intentionally has no `users` table: the simulator calls
internal services rather than authenticating each synthetic transaction.
`SIMULATION_BENCHMARK_RESULTS` has no relationship to fixture accounts; each
row records a run's aggregate metrics.
