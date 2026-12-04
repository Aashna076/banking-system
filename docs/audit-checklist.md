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
| Five required SQL reports | Partially implemented / needs improvement | `database/reports.sql` uses actual tables and configurable customer/threshold variables; duplicate account participation is deduplicated. SQL has not been executed against the local primary database during this audit. |
| EXPLAIN analysis for three application queries | Partially implemented / needs improvement | Historical claims exist in `database/sql_query_performance_analysis.md`, but current plans were not reproduced. `docs/sql-query-analysis.md` records only evidence gathered for this pass. |
| Structured transaction logs and audit data | Already implemented | Transaction events include reference, account IDs, timestamp, worker, operation, outcome, duration and category; failure/rejection audit rows carry duration. Full backend tests passed. |
| Bounded multi-threaded benchmark | Already implemented | Coordinator uses a benchmark-only datasource, resets from a separate baseline, gates normal operations, and invokes a bounded executor (up to 20 workers, queue capacity 1,000). |
| Four 50,000-transaction measured runs | Missing / not verified | No result is claimed. The initial benchmark DB check found two accounts and two baseline rows, but a follow-up read-only fixture check did not complete; the run was stopped before any workload. |
| TPS calculation | Already implemented | Uses total processed transactions divided by elapsed time rather than successful transactions only; regression test passed. |
| Architecture and ER diagrams | Partially implemented / needs improvement | Mermaid diagrams reflect actual components/schemas, but rendering was not validated because no local Mermaid renderer is installed. |
| Design decisions and sample logs | Already implemented | Added notes based on the code and clearly labeled illustrative safe log examples. |
| README setup and developer instructions | Already implemented | Existing README retained and extended with setup, links, SQL/test/benchmark status and troubleshooting. Local credentials remain operator-configured. |
| Backend and frontend verification | Already implemented | `.\mvnw.cmd clean test` passed 103 tests; `npm run build` succeeded. |

## Database checks performed

- The MySQL Windows service was running and the local MySQL client was available.
- A read-only connection confirmed the benchmark catalog name, MySQL version
  `8.0.43`, eight expected benchmark tables, two account rows, and two baseline
  rows.
- The fixture join found two accounts and two linked `10000.00` baselines, but
  neither live account balance matched its baseline. The benchmark coordinator
  has a dedicated baseline reset; a fuller read-only relationship/state check
  did not return after more than two minutes and was stopped.
- No benchmark transaction workload was started. No primary database was
  reset, dropped, or used for benchmark work.
- A read-only primary-database `EXPLAIN` command also did not return output
  within 30 seconds and was stopped. No current plan or SQL report execution
  result is asserted in this audit.
- The full backend suite passed against the separately configured
  `banking_system_test` catalog; the frontend production build succeeded.
