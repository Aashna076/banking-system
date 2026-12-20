# Sample Structured Logs

The examples below are representative, sanitized lines captured from active `logs/banking-system.log` (`#1–#2`) and rotated archive `logs/banking-system.2026-12-14.0.log` (`#3–#8`), formatted by [`logback-spring.xml`](../src/main/resources/logback-spring.xml) (executed against `banking_system_test` and local development runtime; zero raw credentials or primary PII are emitted).

## Log Format & MDC Context

Configured pattern in [`logback-spring.xml`](../src/main/resources/logback-spring.xml):

```text
%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level [%thread] [%X{correlationId:-system}] %logger{48} - %msg%n
```

- **Timestamp:** Local date and millisecond timestamp (`yyyy-MM-dd HH:mm:ss.SSS`).
- **Thread & Correlation ID:** Executing JVM/HTTP worker thread (`[http-nio-8080-exec-*]` or `[main]`) and per-request `MDC` `correlationId` assigned by [`JwtAuthenticationFilter`](../src/main/java/com/banking/transaction/config/JwtAuthenticationFilter.java) (`[system]` when no HTTP request is active).
- **Sanitization Policy:** Passwords, password hashes, JWT tokens, `Authorization` headers, customer names, emails, and transaction monetary amounts are never logged.

## Representative Captured Events

```text
# 1. Authentication event (successful login with durationMs)
2026-12-18 00:10:07.000 INFO  [http-nio-8080-exec-2] [0f912d3d] com.banking.transaction.service.LoginService - operation=LOGIN userId=3 role=CUSTOMER customerId=35 result=SUCCESS durationMs=947

# 2. Admin operation (freeze / unfreeze on bank account entity)
2026-12-18 00:12:26.737 INFO  [http-nio-8080-exec-1] [2208fafb] com.banking.transaction.service.AccountService - operation=UNFREEZE accountId=34 newStatus=ACTIVE result=SUCCESS

# 3. Admin SQL report execution from rotated archive logs/banking-system.2026-12-14.0.log (correlationId + totalElements + durationMs)
2026-12-14 22:29:25.118 INFO  [main] [e3f5fe79] c.banking.transaction.service.AdminReportService - operation=REPORT_CUSTOMER_HISTORY customerId=793 page=0 size=10 totalElements=11 rows=10 result=SUCCESS durationMs=79

# 4. Successful financial transaction from rotated archive logs/banking-system.2026-12-14.0.log (transactionReference, account IDs, durationMs)
2026-12-14 22:29:29.713 INFO  [main] [bd3c1443] c.b.t.service.TransactionExecutionService - event=transaction_processed timestamp=2026-12-14T16:59:29.713419200Z transactionReference=TXN-FE34CAB632594840B5707E32AA717905 accountId=1169 fromAccountId=null toAccountId=1169 operation=DEPOSIT result=SUCCESS durationMs=44 errorCategory=NONE thread=main

# 5. Idempotency key replay from rotated archive logs/banking-system.2026-12-14.0.log (returns existing committed transaction without re-executing)
2026-12-14 22:29:28.115 INFO  [main] [system] c.b.t.service.CustomerTransactionService - event=idempotency_replay transactionReference=TXN-ORIGINAL operation=DEPOSIT result=SUCCESS

# 6. Business-rejected transaction from rotated archive logs/banking-system.2026-12-14.0.log (insufficient balance)
2026-12-14 22:29:30.150 WARN  [main] [9ffeff2d] c.b.t.service.TransactionExecutionService - event=transaction_rejected timestamp=2026-12-14T16:59:30.150196400Z transactionReference=TXN-605833C5098D423A97FE66E72C24020B accountId=1170 fromAccountId=1170 toAccountId=1169 operation=TRANSFER result=REJECTED durationMs=8 errorCategory=INSUFFICIENT_BALANCE thread=main

# 7. Access-control rejection from rotated archive logs/banking-system.2026-12-14.0.log (HTTP 403 logged by SecurityConfig)
2026-12-14 22:29:26.180 WARN  [main] [8032e37d] com.banking.transaction.config.SecurityConfig - operation=ACCESS_CONTROL method=GET uri=/api/admin/reports/top-accounts roles=[ROLE_CUSTOMER] result=FORBIDDEN

# 8. Error / failed transaction from rotated archive logs/banking-system.2026-12-14.0.log (unexpected persistence/database failure logged at ERROR)
2026-12-14 22:29:37.305 ERROR [main] [system] c.b.t.service.TransactionExecutionService - event=transaction_failed timestamp=2026-12-14T16:59:37.305546500Z transactionReference=TXN-162AF2B3B52C431C8889A935DBF813C6 accountId=1230 fromAccountId=null toAccountId=1230 operation=DEPOSIT result=FAILED durationMs=9 errorCategory=PROCESSING_ERROR thread=main
```

## Logging Policy Summary

- **`INFO`:** Successful transactions, idempotency replays, logins, registrations, account freeze/unfreeze actions, report queries, and benchmark lifecycle milestones.
- **`DEBUG`:** Transaction initiation, `PESSIMISTIC_WRITE` row-lock acquisitions, successful JWT verification, customer search metrics, and all non-error benchmark simulation transaction events (`SUCCESS` and business-`FAILED`).
- **`WARN`:** Business rejections (`FROZEN`, insufficient balance, ownership violations), authentication failures, duplicate email registrations, rejected JWTs, `403` access-control denials, and invalid report/pagination arguments.
- **`ERROR`:** Unexpected server/database exceptions (`GlobalExceptionHandler`), benchmark catalog/baseline verification errors, and failed transaction persistence errors.
- **Rotation & Retention:** Daily + `10MB` rolling policy into `logs/banking-system.YYYY-MM-DD.i.log`, keeping up to `14` days / `200MB` total cap. Runtime log files in `logs/` are excluded from Git via [`.gitignore`](../.gitignore).
