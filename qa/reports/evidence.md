# SaveBite QA evidence

Validation run on 2026-11-25 against the local workspace and Docker Compose deployment.

| ISO 25010 area | Result | Evidence |
|---|---|---|
| Functional suitability | PASS (API and role interfaces) | Latest `backend\mvnw.cmd verify`: 5 tests, 0 failures/errors. Covers reservation/stock rules, roles, store and basket CRUD, admin user lifecycle, audit retention, date validation, and 1,000-row filtered pagination in the H2 integration test. Three Playwright scenarios verify customer, merchant, and admin interfaces; their API responses are mocked so the Docker database is not modified. Four active demo baskets are visible through the Docker/PostgreSQL marketplace API. |
| Performance efficiency | PASS (current dataset) | 20 concurrent requests over 10 rounds against Docker: 205/205 HTTP 200; p50 16.96 ms, p95 30.96 ms, max 54.30 ms (limit: p95 < 500 ms). Four active baskets were available during this run. See [performance-latest.json](./performance-latest.json). |
| Compatibility | PASS | Playwright: 10/10 checks pass in Chromium and Firefox, including login, customer/merchant/admin interfaces, keyboard search, and 375 px overflow check. |
| Usability | PASS (basic checks) | Search inputs have accessible names; the marketplace search works with Enter; mobile layout has no horizontal overflow in both tested engines. |
| Reliability | PASS | Concurrent reservation integration test preserves one-unit stock integrity; API restart recovered and all 22 accounts remained persisted. |
| Security | PARTIAL | Full `npm audit` and `npm audit --omit=dev` report 0 vulnerabilities. SpotBugs reports 0 findings after 10 documented exclusions for JPA association accessors; REST controllers serialize DTOs rather than entities. OWASP Dependency-Check 13.0.0 is configured but was not run because `NVD_API_KEY` is absent locally. ZAP 2.17.0 passive baseline completed against `http://localhost:4200`, spidering 13 URLs: 0 High, 1 Medium (CSP header missing), 2 Low (Nginx version disclosed by `Server`; `X-Content-Type-Options` missing), and 2 Informational alerts (suspicious comments and modern web app detection). No active scan was run. See [zap-baseline.html](./zap-baseline.html). |
| Maintainability | PASS | Three Angular unit tests pass for API login, local session state, and the auth interceptor; their detailed results are written to `angular-tests.json` and displayed in the QA dashboard. JaCoCo line coverage: 78.35%; Maven verify enforces a 70% minimum. Backend verification and `npm run build` succeed. Surefire, JaCoCo, Angular, Playwright, performance, npm audit, and SpotBugs results are available under `qa/reports/`. |
| Portability | PASS | `docker compose config --quiet` and `docker compose up --build -d` succeeded without deleting the PostgreSQL volume; all services are running and the web/API return HTTP 200. |
| DAST | COMPLETED (passive baseline; findings require triage) | ZAP 2.17.0 spidered 13 URLs on the authorized local site and completed passive scanning. Results: 0 High, 1 Medium, 2 Low, and 2 Informational alert types. No active scan was run. See [zap-baseline.html](./zap-baseline.html). |

These are local test results, not a claim of formal ISO certification or proof that the application is vulnerability-free. Re-run the listed commands after code or dependency changes.
