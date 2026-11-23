# SaveBite QA evidence

Validation run on 2026-11-23 against the local workspace and Docker Compose deployment.

| ISO 25010 area | Result | Evidence |
|---|---|---|
| Functional suitability | PASS (API) | `backend\mvnw.cmd verify`: 5 tests, 0 failures/errors. Covers reservation/stock rules, roles, store and basket CRUD, admin user lifecycle, audit retention, date validation, and 1,000-row filtered pagination in the H2 integration test. A live filtered basket API request against Docker/PostgreSQL returned HTTP 200. Authenticated Angular screens are not yet covered by end-to-end browser tests. |
| Performance efficiency | PASS (current dataset) | 20 concurrent requests over 10 rounds against Docker/PostgreSQL: 205/205 HTTP 200; p50 15.77 ms, p95 33.74 ms, max 78.30 ms (limit: p95 < 500 ms). The deployed database had 0 available baskets during this run; the separate H2 integration test covers 1,000-row pagination. See [performance-latest.json](./performance-latest.json). |
| Compatibility | PASS | Playwright: 4/4 checks pass in Chromium and Firefox, including keyboard search and 375 px overflow check. |
| Usability | PASS (basic checks) | Search inputs have accessible names; the marketplace search works with Enter; mobile layout has no horizontal overflow in both tested engines. |
| Reliability | PASS | Concurrent reservation integration test preserves one-unit stock integrity; API restart recovered and the 20-account set remained unchanged. |
| Security | PARTIAL | `npm audit --omit=dev`: 0 vulnerabilities. Full npm audit reports 16 moderate transitive development-tool advisories; the available forced remediation would require Angular CLI 22. SpotBugs completed with 11 priority-2 findings (JPA entity reference exposure patterns and the intentional JWT secret validation throw); triage is required. Backend Dependency-Check could not obtain the NVD data because no NVD API key was configured. |
| Maintainability | PASS | JaCoCo line coverage: 78.35%; Maven verify enforces a 70% minimum. Surefire, JaCoCo, Playwright, performance, npm audit, and SpotBugs reports are available under `qa/reports/`. `npm run build` succeeds. |
| Portability | PASS | `docker compose config --quiet` and `docker compose up --build -d` succeeded without deleting the PostgreSQL volume; web/API returned HTTP 200 after rebuilding. |
| DAST | NOT RUN | ZAP's official image could not be pulled: layer downloads repeatedly stalled from both GHCR and Docker Hub. No DAST result is claimed; rerun the documented baseline command when the registry is reachable. |

These are local test results, not a claim of formal ISO certification or proof that the application is vulnerability-free. Re-run the listed commands after code or dependency changes.
