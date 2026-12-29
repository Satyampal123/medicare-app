# 09 · Progress tracker

**Status on 29 December 2026** — Phases 3.5.1 and 3.5.2 are complete and verified. Phase 3.5.3 medicine search and category filtering and Phase 3.5.4 public Medicine Detail API are implemented, verified and formally closed with user approval on 29 December 2026. All five manual search scenarios passed. The latest Maven verification reported BUILD SUCCESS with 387 tests passed across 28 test classes, zero failures, zero errors and zero skipped tests. Phase 3 (Catalog) remains in progress. Further implementation requires separate approval.

| Phase | Status | Evidence or next action |
|---|---|---|
| 0 · Planning | Reviewed | [Document index](../README.md) and [contributor instructions](../AGENTS.md) |
| 1 · Foundation | Verified | Maven compilation and Angular production build passed. Phase 1 excluded schema and API work. |
| 2 · Identity | Verified | C1 and A1. Customer management (A4) remains deferred. |
| 3.1 · Pre-flight | Verified | 10 backend tests, 6 Chrome tests and production Angular build passed. |
| 3.2 · Migrations | Verified | Fresh, restored V1 and partial V2 upgrades passed in isolation. Local V1–V4 succeeded with accounts unchanged. |
| 3.3 · Entities and repositories | Verified | Category, medicine, inventory movement and audit event mappings and persistence tests passed. |
| 3.4 · Shared backend infrastructure | Verified through 3.4.6.6 | Request correlation, common API errors, validation and catalog authorization checks passed. |
| 3.4.6.1–3.4.6.4 · Audit foundations | Complete | Inspection, controlled actions, read-only audit repository and trusted administrator and request resolution. |
| 3.4.6.5 · Audit writer | Complete and verified | The writer requires a writable transaction. Integration tests verified atomic commit and rollback with synthetic category data. |
| 3.4.6.6 · Missing resources | Verified | 325/325 backend tests passed across 21 classes. Three live requests verified safe 404 responses, trusted correlation and protected 401 behavior. |
| 3.5.1 · Public category listing | Verified | Read-only GET /api/v1/categories returns active IDs and names ordered by name then ID ascending. Page defaults to 0 and size to 20, with sizes 1–100. Invalid pagination returns 400. |
| 3.5.2 · Public medicine listing | Verified | Read-only GET /api/v1/medicines returns active cards ordered by name then ID ascending. Both listings share page 0 and size 20 defaults, sizes 1–100 and HTTP 400 validation. |
| 3.5.3 · Medicine search and category filtering | Verified and formally closed | Case-insensitive name and manufacturer substring search, category filtering, combined filters, stable pagination and SQL wildcard escaping implemented. Automated regression and all five manual search scenarios passed. Closure approved on 29 December 2026. |
| 3.5.4 · Public medicine detail | Verified and formally closed | GET /api/v1/medicines/{id} returns active medicine details including description. Inactive and missing medicines return 404. Existing authorization policies remain enforced. Full regression passed 387/387 tests across 28 classes. Milestone numbering and closure approved on 29 December 2026. |
| Remaining Catalog features | Pending | Administrator category and medicine management, inventory adjustments and movement history, Angular catalog screens, browser-to-server integration and end-to-end workflows remain pending. |
| 4 · Cart | Not started | C4 |
| 5 · Files | Not started | C5 |
| 6 · Placement and review | Not started | C6, A5 |
| 7 · Fulfillment | Not started | C7, A6–A7 |
| 8 · Release readiness | Not started | [Release gates](07-security-rules.md) |

## Public medicine detail verification · 29 December 2026

### Implementation

The public Medicine Detail API provides read-only access to active medicine records through GET /api/v1/medicines/{id}.

The response contains id, categoryId, sku, name, manufacturer, pack, description, imageUrl, price, inStock and requiresPrescription.

The implementation excludes internal image keys, raw stock quantities and administrative fields. The imageUrl field returns null until approved image assets are implemented. Prices are returned as decimal strings.

Inactive and nonexistent medicines return the same safe RESOURCE_NOT_FOUND response with HTTP 404.

Invalid medicine IDs reaching controller validation return HTTP 400. Negative and nonnumeric paths are rejected by the existing deny-by-default authorization rules before reaching the controller.

### Automated verification

The medicine controller, medicine query service, response DTOs, controller tests, service tests, OpenAPI integration tests and catalog authorization tests were updated.

Automated tests cover:

- Successful retrieval of active medicine details.
- Response field validation.
- Invalid medicine IDs.
- Missing and inactive medicine records.
- Anonymous, CUSTOMER and ADMIN access.
- Invalid bearer token rejection.
- Existing forbidden route behavior.
- Query parameter authorization behavior.
- OpenAPI route registration.
- Regression of medicine listing, search and category filtering.

Initial full regression executed 385 tests with three failures and zero errors or skips. The failures involved outdated OpenAPI route expectations and authorization tests that still expected placeholder HTTP 204 responses for missing medicine records.

The OpenAPI expectations and authorization assertions were updated to reflect the implemented medicine detail contract. Authorization tests were strengthened with deterministic active, inactive and missing medicine fixtures.

Focused regression tests passed. The final full Maven verification reported BUILD SUCCESS.

| Verification metric | Result |
|---|---:|
| Test classes | 28 |
| Tests executed | 387 |
| Tests passed | 387 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |
| Pass rate | 100% |

The supplied Surefire reports confirmed the final test totals.

### Test environment

| Component | Configuration |
|---|---|
| Operating system | Windows |
| Java | OpenJDK 17 |
| Maven | 3.9.16 |
| Test database | MySQL 8.0.46 |
| Test database port | 3307 |
| Test schema | medicare_test |
| Development database port | 3306 |
| Development schema | medicare |
| Verification command | mvn clean verify |
| Result | BUILD SUCCESS |

A separate MySQL test instance was initialized outside the repository. The dedicated medicare_test account was restricted to the test schema.

The isolated test configuration used the expected JDBC URL, dedicated database username, password, server UUID and test JWT secret. Database-backed tests ran against the isolated instance rather than the development database.

Initial authentication test failures caused by missing test environment variables were resolved by configuring the required isolated database settings. AuthenticationTest subsequently passed.

Database credentials and JWT secrets must not be committed to the repository.

### Manual Swagger verification

The application was started locally on port 8080 using the development MySQL instance on port 3306.

Swagger UI was used to exercise the public catalog APIs with synthetic local categories, active medicines and an inactive medicine.

| Verification scenario | Observed result |
|---|---|
| Public medicine listing | HTTP 200 |
| Active medicine detail | HTTP 200 |
| Second active medicine detail | HTTP 200 |
| Inactive medicine detail | HTTP 404 |
| Nonexistent medicine detail | HTTP 404 |
| Zero medicine ID | HTTP 400 |
| Anonymous negative medicine ID path | HTTP 401 |
| Medicine name search | HTTP 200 |
| Category filtering | HTTP 200 |
| Invalid bearer token | HTTP 401 |
| CUSTOMER authentication and profile | HTTP 200 |
| CUSTOMER active medicine detail | HTTP 200 |
| CUSTOMER access to admin profile | HTTP 403 |
| ADMIN authentication and profile | HTTP 200 |
| ADMIN access to admin profile | HTTP 200 |
| ADMIN active medicine detail | HTTP 200 |
| ADMIN inactive medicine detail | HTTP 404 |

Manual results are based on reported local responses and supplied evidence. Not every response body was independently reviewed.

Synthetic categories and medicines were inserted directly into the local development database for manual testing. A dedicated synthetic account was promoted to ADMIN locally for authorization verification.

These direct SQL operations were limited to local testing and do not establish production administrative service behavior or audit integration.

### Outstanding verification and cleanup

- Confirm application shutdown after manual verification.
- Stop the isolated MySQL test process when no further regression is required.
- Review local synthetic accounts and medicine data before any approved cleanup.
- Complete documentation synchronization and final Git review.
- Obtain approval before committing, pushing or starting another implementation milestone.

The isolated test directory must not be removed without separate approval. Preserve the development database, existing accounts and migration history.

## Phase 3.5.3 verification · 28 December 2026

Medicine search and category filtering were implemented in the public medicine listing API.

The implementation supports case-insensitive name and manufacturer substring matching, category filtering, combined filters, stable pagination and SQL wildcard escaping.

Controller, service, integration and OpenAPI tests were updated. Maven verify reported BUILD SUCCESS.

Subsequent full backend regression on 29 December 2026 passed 387/387 tests, including existing medicine listing and search regression coverage.

Manual Swagger name search and category filtering returned HTTP 200. Blank-search verification was pending on 28 December and was resolved on 29 December 2026.

### Manual search verification · 29 December 2026

| Scenario | Observed result | Status |
|---|---|---|
| Omitted q | HTTP 200 with active medicines | Passed |
| Explicit empty q | HTTP 400, INVALID_INPUT, field error for q | Passed |
| Whitespace-only q | HTTP 400, INVALID_INPUT, field error for q | Passed |
| Mixed-case q=pArAcEtAmOl | HTTP 200, Paracetamol 500mg, totalElements 1, totalPages 1 | Passed |
| Nonmatching q=zznonexistentmedicinezz | HTTP 200, empty items, totalElements 0, totalPages 0 | Passed |

Both blank-search responses contained the q validation message `Must contain 1 to 100 characters` and matching request correlation headers and body IDs. The default listing screenshot did not show the entire response body or pagination totals. All five scenarios passed based on the supplied local evidence; no backend correction was required.

### Milestone closure · 29 December 2026

The user explicitly approved closure of Phase 3.5.3 and numbering and closure of Phase 3.5.4. These approvals do not close the entire Catalog phase or authorize further implementation, deployment, commits, pushes or deletion of local test resources.

## Phase 3.5.2 verification · 25 December 2026

Focused runs passed 3 medicine service tests, 16 medicine controller tests, 13 category controller tests, 66 authorization tests and 4 medicine integration tests. Anonymous, CUSTOMER and ADMIN listing requests succeeded. Invalid bearer tokens returned 401. Supplying `q`, `categoryId` or both returned 400 with correlated field errors.

The full Maven suite passed **365/365 across 27 classes** with zero failures, errors or skips and exit code 0. The 342 previous tests and 23 additions passed. Disposable MySQL 8.0.44 applied V1–V4 and passed Hibernate validation. HTTP tests checked active-only pages, equal-name ordering, decimal prices, null image URLs and unchanged medicine rows and audit and movement counts. A clean isolated HTTP request returned 200 with empty items, zero totals and a fresh request ID. Both disposable environments were removed.

## Phase 3.5.1 verification · 25 December 2026

Focused Maven runs passed 2 service tests, 13 controller tests, 66 catalog authorization tests and 2 HTTP integration tests. Category GET checks now exercise the production controller for anonymous, CUSTOMER and ADMIN requests. Invalid tokens and forbidden routes remain covered.

The full Maven run passed **342/342 tests across 24 classes** with zero failures, errors or skips and exit code 0. Fresh Surefire reports confirmed all 325 previous tests and 17 additions. Disposable MySQL 8.0.44 passed Flyway V1–V4 and Hibernate validation for five entities. Integration tests compared populated pages against active rows and checked an empty page beyond the last result.

A separate isolated HTTP GET with page 0 and size 20 returned 200, an empty items array, zero totals and a fresh server UUID on a clean schema. Both disposable environments were removed. The development database was untouched.

## Phase 3.4.6.5 historical regression · 25 December 2026

Phase 3.4.6.5.6 ran the full Maven test suite on isolated, disposable MySQL 8.0.44. Maven reported **BUILD SUCCESS** with exit code 0. All 21 fresh Surefire reports agreed with the test totals.

| Test classes | Executed | Passed | Failures | Errors | Skipped |
|---:|---:|---:|---:|---:|---:|
| 21 | 324 | 324 | 0 | 0 | 0 |

The **99 audit-related tests** are included in the 324/324 passing tests.

| Audit test class | Passed |
|---|---:|
| `AuditActionTest` | 12 |
| `AuditEventTest` | 8 |
| `AuditEventRepositoryTest` | 12 |
| `AuditRepositoryContractTest` | 2 |
| `AuditContextResolverTest` | 29 |
| `AuditWriterTest` | 23 |
| `AuditWriterIntegrationTest` | 13 |
| **Total** | **99** |

- Flyway applied and validated V1–V4 on `medicare_test`. Hibernate validated all five mapped entities. Foreign-key checks were enabled.
- The regression never accessed the development database. Cleanup confirmed that both disposable MySQL processes exited, the listener closed and the temporary directory was removed.
- All 116 project files in the regression inventory retained their SHA-256 hashes. No source files changed. The inventory excludes generated build output.
- The integration tests used synthetic category fixtures. Audit integration into production administrative services and concurrent inventory adjustments remain unverified.

## Phase 3.4.6.5 milestones

| Phase | Status | Evidence |
|---|---|---|
| 3.4.6.5.1 · AuditWriter implementation | Complete | `recordSuccess` resolves the administrator and request UUID and persists a controlled success event. |
| 3.4.6.5.2 · AuditWriter unit tests | Complete | All 23 database-free writer tests passed. |
| 3.4.6.5.3 · Integration-test inspection | Complete | Reviewed transaction boundaries, test isolation and failure scenarios. |
| 3.4.6.5.4 · Integration-test implementation | Complete | Added `AuditWriterIntegrationTest` using the Spring-managed writer and explicit transactions. |
| 3.4.6.5.5 · Focused integration verification | Complete | All 13 tests passed, including rollback on an actor foreign-key violation. |
| 3.4.6.5.6 · Full backend regression | Complete | 324/324 passed across 21 classes. Database cleanup and file integrity verified. |

## Build evidence and outstanding risks

On 2026-12-23 Maven 3.9.16 compiled Spring Boot 4.2.0 using Java 17.0.12. Angular CLI 17.3.17 built Angular 17.3.12 with TypeScript 5.4.5 and Node 18.20.8. See [build commands](../README.md).

Angular 17 is outside support. npm reported 64 vulnerabilities across the installed tree (4 low, 31 moderate, 25 high, 4 critical). Review runtime and tooling exposure before deployment. No forced upgrades applied. Phase 2 tested HTTP authentication and Flyway on isolated MySQL 8.0.44. Browser tests mock HTTP. Full browser-to-server integration, rate limits, MFA and production deployment remain outstanding.

On 2026-12-29 the full backend Maven verification passed 387/387 tests across 28 classes using Java 17 and isolated MySQL 8.0.46. No failures, errors or skips were reported.

Remaining risks and limitations:

- Production administrative catalog and inventory service integration remains pending.
- Administrative audit integration and concurrent stock adjustments remain unverified.
- Angular catalog screens and full browser-to-server integration remain pending.
- Local synthetic data and isolated test environment cleanup remain outstanding.
- Framework support and previously reported dependency vulnerabilities remain unresolved.
- Production security, operational readiness and privacy controls require separate verification.

Successful backend verification does not authorize production deployment or establish completion of the entire Catalog phase.

## Local migration recovery completed

On 2026-12-23 the pre-V2 backup was saved under %LOCALAPPDATA%/MediCare/Backups/medicare-pre-V2-20261223-174056.sql.dpapi using Windows CurrentUser protection. Restore verification used a separate MySQL 8.0.44 instance. Preserve this file and its Windows profile. The schema-only comparison allowed redundant explicit utf8mb4 declarations on five Flyway history columns. All user data and definitions matched exactly.

The local verifier initially timed out on V2. Workbench connection 33 held a shared metadata lock on users. Only the waiting verifier query was canceled. Connection 33 stayed open at the user's request. At that point, V1 had succeeded, users and Flyway history were unchanged, and the empty categories table matched the isolated schema. The full-schema check initially returned 1146 because the remaining Phase 3 tables did not yet exist.

After the Workbench transaction was released, both prechecks found no active InnoDB transaction, conflicting metadata lock or migration. The V1 history and users matched the backup. Flyway applied V2–V4 in order. MySQL warning 1050 was expected because V2 preserved the verified categories table. All four history rows succeeded. The six tables have four foreign keys, 17 enforced CHECK constraints, six primary keys and three unique constraints. All four Phase 3 tables were empty. The users definition and both active accounts matched the backup exactly. Spring Boot started with Hibernate validation enabled on a temporary loopback port. The verifier was stopped after startup.

## Decisions to confirm

| Topic | Proposed default | Resolve by |
|---|---|---|
| Sales model | INR, cash on delivery, inclusive pricing and one warehouse | Checkout design |
| Inventory | Deduct on placement, restore on rejection, low stock at ten packs | Inventory implementation |
| Prescription process | One file per restricted order, manual review after placement, 5 MiB maximum | Upload implementation |
| Infrastructure | Same-origin bearer JWT, private storage, private scanning and Flyway | Relevant setup phase |
| Production | Jurisdiction, review authority, retention, MFA provider and supported dependency versions remain open | Before live use |
| Medicine detail milestone | Phase 3.5.4 numbering and closure approved | Resolved on 29 December 2026 |
| Next Catalog implementation | Administrative category management, subject to separate approval | After current milestone review |
| Local test cleanup | Preserve existing data and remove only explicitly approved synthetic resources | After verification |

## Update log

The remaining work in each entry reflects the status on that date. See the milestone table above for current status.

| Date | Work | Verification | Remaining |
|---|---|---|---|
| 2026-12-23 | Initial documentation | Documentation scope only. No application tests available. | User approval before phase 1 |
| 2026-12-23 | Cross-document review | Checked requirements, stack compatibility, schema, workflows, REST contracts and permissions. No runtime verification. | Angular support, commercial defaults and live review controls remain open. |
| 2026-12-23 | Phase 1 approved and initialized | Both requested builds passed | Review dependency findings and await Phase 2 approval |
| 2026-12-23 | Phase 2 approved. JWT and BCrypt supersede session cookies and Argon2. | Both pre-flight builds passed. Maven verify passed 7 HTTP integration tests on MySQL. Chrome Headless passed 6 Angular tests. Production build passed. | Phase 3 awaits approval. |
| 2026-12-23 | Local Phase 2 verification | Isolated MySQL V1 succeeded. HTTP through Angular proxy returned 201 registration, 200 login, 200 profile and 403 customer admin access. Direct profile returned 200. | Use matching loopback addresses. Persistent local DB credentials and JWT key remain unset. [Postman collection](MediCare-Auth.postman_collection.json) |
| 2026-12-23 | Phase 2 configuration and login diagnosis | Maven verify passed 10 tests. Packaged startup succeeded with isolated MySQL and rejected missing settings. Read-only credential check completed. | No account changes. Phase 3 awaits approval. |
| 2026-12-23 | Phase 3.1 and 3.2 approved | Pre-flight passed. V2–V4 tested on isolated MySQL including interrupted V2 recovery. | Local V2 pending lock release. |
| 2026-12-23 | Phase 3.2 completed locally | Flyway V4, schema constraints, exact user preservation and application startup verified. | Await approval for Phase 3.3. |
| 2026-12-25 | Phase 3.4.6.5 completed | Full backend regression passed on disposable MySQL. Verified all 21 reports and cleanup. | Catalog business integration remains pending. |
| 2026-12-25 | DOC-1 documentation synchronization | Reconciled contributor instructions, roadmap and tracker with the verified regression. | Clarify the Phase 3.4.6.6 objective before seeking implementation approval. |
| 2026-12-25 | Phase 3.4.6.6 and Phase 3.5.1 | Missing-resource handling and public category listing verified by regression and isolated HTTP requests. | Await separate approval for remaining catalog work. |
| 2026-12-25 | Phase 3.5.2 | Public medicine listing and shared pagination verified. | Await separate approval for Phase 3.5.3. |
| 2026-12-28 | Phase 3.5.3 - Medicine Search and Category Filtering | Maven verify reported BUILD SUCCESS. Implemented case-insensitive name/manufacturer search, category filtering, combined filters, pagination preservation and SQL wildcard escaping. Controller, service, integration and OpenAPI tests updated. | Swagger blank-search manual behavior remains unresolved. Phase pending final review and approval. |
| 2026-12-29 | Isolated MySQL test configuration | Dedicated MySQL 8.0.46 test instance configured on port 3307. Required test environment variables configured. AuthenticationTest passed. | Test process and directory cleanup remain pending. |
| 2026-12-29 | Public Medicine Detail API, proposed Phase 3.5.4 | Implemented active medicine detail retrieval, description response, input validation and safe missing-resource handling. | Formal milestone numbering and closure await confirmation. |
| 2026-12-29 | OpenAPI and authorization regression corrections | Updated outdated route expectations and HTTP response assertions. Strengthened authorization tests with deterministic fixtures. | Final review and documentation synchronization. |
| 2026-12-29 | Full backend regression | Maven clean verify reported BUILD SUCCESS. All 387 tests passed across 28 classes with zero failures, errors or skips. | Preserve test evidence and obtain milestone closure approval. |
| 2026-12-29 | Manual Swagger verification | Public medicine listing, detail, search, category filtering, authentication and role authorization exercised with synthetic local data. | Blank-search verification and local synthetic-data cleanup remain outstanding. |
| 2026-12-29 | Documentation synchronization | API contract and development phases updated. Progress tracker records current implementation and verification evidence. | Verify tracker changes, update AGENTS.md and complete final Git review before approved commit. |
| 2026-12-29 | Final manual search verification | All five scenarios passed, including explicit empty and whitespace-only q, mixed-case search and nonmatching search. | No further blank-search verification pending. |
| 2026-12-29 | Phase 3.5.3 and Phase 3.5.4 milestone closure | User explicitly approved Phase 3.5.3 closure and Phase 3.5.4 numbering and closure. | Remaining Catalog work requires separate approval. |
| 2026-12-29 | Final documentation synchronization | AGENTS.md, API documentation and development phases reviewed; phase plan UTF-8 and line endings verified. Tracker updated to reflect closure. | Verify local tracker replacement, final Git review and environment cleanup; obtain separate approval before commit or push. |

For each subsequent change record date, phase, affected features, checks and results, open issues and next action. Mark Verified only with evidence against the [phase exit criteria](08-development-phases.md).
