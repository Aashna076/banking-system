# Project Audit Checklist

Audit scope: the existing Spring Boot, React/Vite, MySQL and Maven project in
this repository. Files were inspected without reading or changing the root
`.env` contents. "Verified" below describes source/configuration review; runtime
verification is called out separately.

| Requirement | Status | Audit finding |
|---|---|---|
| Existing Java backend, entities, repositories, services, controllers and DTOs | Already implemented | Layered Spring Data JPA application with customer, account, application, transaction, audit, failure and benchmark-result models. |
| React frontend and backend API integration | Already implemented | React Router pages cover login/signup, customer operations and admin dashboards; the frontend uses `VITE_API_BASE_URL`. |
| Maven and frontend dependency manifests | Already implemented | `pom.xml` targets Java 21 and Spring Boot; `frontend/package.json` defines Vite build/lint scripts. |
| Authentication and role authorization | Already implemented | Stateless JWT filter and Spring Security role checks protect customer, admin and simulation APIs. |
| Normalized primary schema and relationships | Partially implemented / needs improvement | `schema.sql` now includes the mapped user and account-application tables, account/application link and idempotency key. Existing `CREATE TABLE IF NOT EXISTS` scripts do not migrate existing installations; apply reviewed additive migrations before relying on changed columns. |
| Primary/benchmark database separation | Already implemented | Separate benchmark pool, explicit route context, database-name validation and no credential fallback. Benchmark execution fails closed when the datasource is unavailable. |
| Constraints and indexes | Partially implemented / needs improvement | PK/FK/unique/check constraints and query indexes exist; index purposes are documented in `database/indexes.sql`. Verify/add these indexes using a reviewed migration on pre-existing schemas. |
| Five required SQL reports | Implemented and verified | Available via `database/reports.sql`, `/api/admin/reports/**` REST APIs, and the Admin Panel `/admin/reports` page (`AdminReportIntegrationTest` + `AdminReportServiceTest` passing against `banking_system_test`). |
| EXPLAIN analysis for application queries | Implemented and verified | Read-only MySQL 8.0.43 `EXPLAIN` plans captured against `banking_system` and documented in [`docs/sql-query-analysis.md`](sql-query-analysis.md), including the disjoint `UNION ALL` + `:branchLimit` customer-history optimization. |
| Structured transaction logs and audit data | Implemented and verified | Transaction events include reference, account IDs, timestamp, worker, MDC `correlationId`, operation, outcome, duration, and error category via `logback-spring.xml` (`sample-logs.md`). |
| Bounded multi-threaded benchmark | Implemented and verified | Coordinator uses a benchmark-only datasource, resets from a separate baseline, gates normal operations, and invokes a bounded executor (1–20 workers, queue capacity 1,000) via CLI only. |
| Four 50,000-transaction measured runs | Executed and recorded | All four configurations (`1 / 5 / 10 / 20` workers) completed against `banking_system_benchmark` on `2026-12-10` with `Successful + Failed = 50,000` on every run; see [`docs/performance-analysis.md`](performance-analysis.md). |
| TPS calculation | Implemented and verified | Uses total processed transactions divided by elapsed time rather than successful transactions only; regression test passed. |
| Architecture and ER diagrams | Implemented and verified | GitHub-compatible Mermaid diagrams in [`docs/architecture-diagram.md`](architecture-diagram.md) and [`docs/er-diagram.md`](er-diagram.md) align with controller/service DI, datasource routing, and domain schemas (note `banking_system` retains 4 legacy non-model tables). |
| Design decisions and sample logs | Implemented and verified | [`docs/design-decisions.md`](design-decisions.md) and sanitized [`docs/sample-logs.md`](sample-logs.md) reflect the active implementation, `EXPLAIN` verification, and Logback active/rotated file patterns. |
| README setup and developer instructions | Implemented and verified | Root [`README.md`](../README.md) and [`frontend/README.md`](../frontend/README.md) document setup, database isolation, APIs, reports, CLI benchmarks, and test commands. |
| Backend and frontend verification | Implemented and verified | Backend: persisted `target/surefire-reports` XMLs verify `177` tests passed (`0` failures/errors/skipped) against `banking_system_test`. Frontend: `frontend/dist` build exists and `10` helper tests exist; `npm run lint` (`eslint .`), `node --test`, and `npm run build` are verified when run manually (`npm run lint` / `node --test` output is not persisted on disk by default). |

## Verification Scope Notes

- Automated backend tests execute strictly against `banking_system_test` (guarded by `TestDatabaseSafetyInitializer`), leaving `banking_system` and `banking_system_benchmark` isolated.
- Read-only MySQL `8.0.43` checks verified all 7 active primary domain tables, `V001` defaults, query indexes, `EXPLAIN` plans on `banking_system`, and clean separation of the 8 benchmark tables in `banking_system_benchmark`. Live `banking_system` intentionally retains 4 legacy/pre-isolation tables (`account_balance_backup_20261129`, `account_balance_baseline`, `benchmark_account_balance_baseline`, `simulation_benchmark_results`) untouched alongside the active domain schema.
- Assignment reference PDFs were used locally by the user and are not committed in the repository.
