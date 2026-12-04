# Sample Transaction Logs

The captured examples below came from the successful full backend test run.
They are genuine application log messages from automated tests, not live
customer transactions; their references and account IDs belong to generated
test fixtures. The standard Logback prefix is omitted. Timestamps are UTC
`Instant` values. Amounts, names, credentials, JWTs, and full account
information are not logged.

```text
event=transaction_processed timestamp=2026-12-04T04:46:10.960205300Z transactionReference=TXN-1DF754F1DB7940D081B511EDDE71EDB4 accountId=99 fromAccountId=null toAccountId=99 operation=DEPOSIT result=SUCCESS durationMs=76 errorCategory=NONE thread=main
event=transaction_rejected timestamp=2026-12-04T04:46:11.737327400Z transactionReference=CONC-7000-59c0ff11-2648-488e-b847-4bafa1fea321 accountId=106 fromAccountId=106 toAccountId=null operation=WITHDRAWAL result=REJECTED durationMs=36 errorCategory=INSUFFICIENT_BALANCE thread=pool-8-thread-1
event=transaction_failed timestamp=2026-12-04T04:46:12.451690700Z transactionReference=TXN-34AEA825661446E5AB8EF41EB547556F accountId=112 fromAccountId=null toAccountId=112 operation=DEPOSIT result=FAILED durationMs=270 errorCategory=DATA_INTEGRITY_VIOLATION thread=pool-10-thread-2
```

Normal successful operations are logged at INFO, business rejections at WARN,
and unexpected processing/data-integrity failures at ERROR. Successful
benchmark events are DEBUG so the default INFO logging level does not produce
one success line per synthetic transaction. Audit rows retain result, reason,
account, worker name, and execution duration.
