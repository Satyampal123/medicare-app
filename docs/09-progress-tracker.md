# 09 · Progress tracker

**30 December 2026** — **Phase 3 backend APIs complete, verified, accepted and published.** The user formally accepted all 11/11 (100%) Catalog and Inventory operations published to GitHub main. Full regression and independent packaging each passed 797/797 tests across 48 suites.

**API coverage** — Published Phase 3 backend covers 16/36 documented operations (44.4%). The locally verified Phase 4 integration worktree covers 19/36 operations (52.8%), leaving 17. Against the historical provisional denominator of 41, local coverage is 19/41 (46.3%), leaving 22 including five undefined operations. These percentages measure backend API coverage only. Phase 4 publication remains pending.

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
| 3.5.3 · Medicine search and category filtering | Verified | Optional q and categoryId now work individually and together on the existing medicine listing. |
| 3.5.4 · Public medicine detail | Verified | Active medicine cards include a description on the detail route only. Missing and inactive medicines return the same safe 404. |
| 3.6.1 · Admin category listing | Verified | ADMIN can page through all categories or filter by activity without writing audit events. |
| 3.6.2 · Admin category creation | Verified | ADMIN can create an active category. The category and its success audit commit atomically. |
| 3.6.3 · Admin category editing and activation | Verified | ADMIN can rename and change activity through a single versioned PATCH. |
| 3.7.1 · Admin medicine listing | Verified | Read-only GET with six optional parameters, exact stock and version, private image storage and shared search predicates. |
| 3.7.2 · Admin medicine creation | Merged via PR #4 (`fb74bbe`) | ADMIN-only POST with strict input, category locking, global SKU uniqueness, zero stock and atomic audit. |
| 3.7.3 · Admin medicine editing, activation and deactivation | Merged via PR #4 | Feature commit `c98608e`. |
| 3.8.1 · Administrator stock adjustments | Accepted and published | PR #5 included `99ca964`. Historical discrepancy unresolved. |
| 3.8.2 · Inventory movement history | Accepted and published | PR #5 included `6b30c05`. |
| 3.8.3 · Backend reconciliation | Complete | Angular customer catalog and administrative catalog and inventory screens, end-to-end workflow acceptance and production release readiness remain pending. |
| 4 · Shopping Cart | Backend locally verified | C4. All three Cart APIs implemented. Integrated regression 915/915 passed. Packaging and focused Swagger verification passed. Git publication, Angular Cart screens and end-to-end acceptance remain pending. |
| 5 · Prescription Management | Preliminary handover assessed | C5. Separate approvals required for detailed planning and implementation. |
| 6 · Placement and review | Not started | C6, A5 |
| 7 · Fulfillment | Not started | C7, A6–A7 |
| 8 · Release readiness | Not started | [Release gates](07-security-rules.md) |

## Phase 4 Shopping Cart integration verification · 30 December 2026

**BACKEND LOCALLY VERIFIED AND COMMITTED — PUBLICATION PENDING**

Phase 4 was developed by Ankur and selectively integrated into the latest Phase 3 main baseline at `33d6d1509f9f1c2afd480735fe946020bc5df3ed` using the separate `integration/phase4-cart` worktree.

### Implementation scope

- GET /api/v1/cart
- PUT /api/v1/cart/items/{medicineId}
- DELETE /api/v1/cart/items/{medicineId}
- CUSTOMER-only authorization and authenticated cart ownership.
- Persistent carts and cart items through V5__carts.sql.
- Versioned mutations, customer-level locking and current cart quotes.
- Current medicine pricing, availability and checkout eligibility.
- No inventory deduction or reservation during cart operations.
- Existing Phase 3 catalog and inventory implementation preserved.

### Verification results

| Verification | Result |
|---|---|
| Original Phase 4 backend regression | 504/504 passed |
| Integrated production compilation | Passed |
| Integrated test compilation | Passed |
| Integrated full backend regression | 915/915 passed |
| Final regression failures | 0 |
| Final regression errors | 0 |
| Final regression skipped tests | 0 |
| Executable JAR packaging | Passed |
| Flyway migrations | V1–V5 applied in isolation |
| OpenAPI | 16 paths, 19 operations |
| Focused integrated Swagger milestones | 10/10 completed |
| Isolated runtime cleanup | Completed |

The first integrated regression reported 859 passing tests and 56 errors. Schema initialization and isolated MySQL trigger configuration required correction. The second run passed 914 tests with one AuditEventRepositoryTest failure. Following an approved reset of the disposable integration test schema and migration initialization, the final run passed all 915 tests.

The cause of the earlier audit test discrepancy was not conclusively established. Earlier reports remain preserved.

### Packaged artifact

- Path: backend/target/medicare-0.0.1-SNAPSHOT.jar
- Size: 64,535,549 bytes
- SHA-256: 645074E5EC933D5985757BFE30901A0E6601079D585BA97568DCB74BB7A7B7E7
- Java: 17.0.2
- Maven: 3.9.16
- MySQL: 8.0.46

Packaging skipped test execution and preserved all 326 previously retained regression report files without hash differences.

### Integrated Swagger verification

Synthetic administrator and customer accounts were used on isolated MySQL. Inventory stock was increased to 10 packs. A customer cart containing 5 packs returned version 2 and a total of 250.00 with checkout eligibility enabled.

An administrator reduced stock to 3 packs. The subsequent cart quote retained version 2 but reported the line as unavailable and disabled checkout.

Deleting the final line returned version 3, an empty cart and a total of 0.00.

Customer access to an administrator endpoint and unauthenticated cart access were denied.

### Evidence and preservation

- Original Phase 4 worktree and backups preserved.
- Integration backup verified with 387/387 matching file hashes.
- Thirteen new backend and test files selectively transferred.
- Three existing backend and test files reconciled.
- Existing V1–V4 migrations preserved.
- Earlier and final Surefire reports retained under backend/target/.
- Isolated test and Swagger MySQL instances stopped.
- Existing development MySQL service preserved.

### Outstanding limitations

- Some manual Swagger results rely on user confirmation rather than retained raw responses.
- OpenAPI numeric request field representation requires future correction.
- Dedicated expired JWT Cart coverage remains deferred.
- Deterministic server-side lock overlap and dedicated lock failure handling remain deferred.
- Integrated category invariant and dedicated uniqueness error mapping checks remain deferred.
- Earlier audit test isolation discrepancy remains unresolved.
- Synthetic administrator role assignment used isolated SQL and bypassed normal business audit.
- Angular Cart screens, end-to-end acceptance and production readiness remain pending.
- Phase 4 backend committed at b182d53. Push, pull request and merge require separate approval.

The original 504-test run and integrated 915-test run overlap and must not be added together.


## Phase 3.8.3 backend acceptance · 30 December 2026

The user accepted the existing automated, isolated and user-confirmed evidence. The overlapping runs below count separately. Documentation closure involved no new tests or runtime checks. Earlier entries retain the status at the time of each observation.

| Accepted Phase 3.8.2 evidence | Result |
|---|---|
| Unit, focused, concurrency and history | 78/78 unit, 564/564 focused, 49/49 concurrency and history |
| Full regression and independent packaging | Each 797/797 across 48 suites |
| Isolated application API status checks | 43/43 |
| OpenAPI and Swagger | 16 operations documented and 16 rendered |
| Packaged source integrity | 111/111 |
| Development Postman | 15/15 user-confirmed |

### Limitations retained after acceptance

- L01 — Medicine ID 3 was reported at version 7 and later observed at version 0. The discrepancy remains unresolved.
- L02 — The cause of the historical database divergence remains unknown.
- L03 — Raw historical Postman responses are unavailable.
- L04 — Historical medicine, ledger and audit grids are incomplete. Selected fixtures cannot establish database-wide absence of writes.
- L05 — The complete Phase 3.8.2 pre-test audit grid is missing.
- L06 — The running development JAR’s absolute path was not independently verified.
- L07 — Four isolated authentication calls deliberately retained status only, excluding bodies.
- L08 — Some early milestones rely partly on tracker records.
- L09 — The user explicitly accepted the missing Phase 3.6.3 manual verification evidence.
- L10 — The independent review ZIP excluded raw Surefire XML and the JAR binary.
- L11 — Concurrent changes can shift offset pagination between requests.
- L12 — Durable inventory adjustment idempotency remains deferred.
- L13 — Production-scale performance verification remains pending.
- L14 — Five operations in the provisional denominator of 41 remain undefined.
- L15 — A4 customer administration still lacks an approved roadmap phase.

## Phase 3.8.2 development acceptance · 30 December 2026

**Accepted by the user. Commit and publication are pending.** The ADMIN-only, read-only `GET /api/v1/admin/medicines/{id}/movements` reuses the existing repository, movement DTO and pagination utilities. It orders by `createdAt DESC, id DESC` in a `REPEATABLE_READ` transaction. It does not change stock, insert movements or write business audits.

**User-confirmed Postman results (15/15).** The user confirmed both statuses and values. Default history, pages 0–2 at size 3, an out-of-range page, empty history, unsupported sort with fixed ordering and public detail returned 200. A missing medicine returned 404. Negative page, invalid size, offset overflow and duplicate pagination returned 400. Missing credentials returned 401 and CUSTOMER access returned 403. Raw Postman responses were unavailable.

**User-supplied PowerShell observations.** PID 14980 stopped, port 8080 became free and MYSQL80 stayed running. PID 25080 then listened on 8080. Development OpenAPI included the history endpoint among 16 operations (8 GET, 6 POST, 2 PATCH). The user also confirmed the artifact checksum in PowerShell. The new Java command line was unavailable, so the running JAR’s absolute path was not independently established.

**User-supplied development SQL observations.** At 2026-12-30 13:17:52.617151 before testing, the database was `medicare`, UUID `f3e90ce5-96f7-11f0-b946-a841f419d5f3`, port 3306, connection 130, autocommit 1. The final summary was:

| ID | SKU | Stock | Version | Active | Movements | Audits |
|---:|---|---:|---:|---:|---:|---:|
| 1 | TEST-MED-372-001 | 0 | 8 | 1 | 0 | 13 |
| 3 | TEST-MED-373-001 | 0 | 0 | 1 | 0 | 1 |
| 4 | MC381-MANUAL-001 | 0 | 7 | 1 | 7 | 8 |

Medicine 4’s before-and-after screenshots showed matching ADJUSTMENT rows for actor 1. Newest first, movement IDs 7 through 1 had deltas −1, −9, −1, −109, −5, +25, +100 and corresponding balances 0, 1, 10, 11, 120, 125, 100. Final audit IDs 23–30 were all SUCCESS for actor 1 and target MEDICINE 4, with one MEDICINE_CREATED, two STOCK_INCREASED and five STOCK_DECREASED events. The pre-test count was eight. The complete pre-test audit grid was unavailable. No changes were observed in the inspected medicine state, movements or audit counts. These observations cannot establish database-wide absence of writes. Medicine 3’s historical version discrepancy remains unresolved.

**Evidence retention.** The independent ChatGPT review ZIP excluded raw Surefire XML and the JAR binary. Local verification matched 111/111 packaged inputs and the JAR below. Checksums matched for the original evidence (462/462), corrected amendment (102/102) and development preflight (6/6). Under `backend/target/evidence/382/`, see `main-baseline-20261230-125639/review.zip`, `development-preflight-20261230073612Z/` and `final-acceptance-20261230075924Z/`. Closure used existing evidence only.

## Phase 3.8.2 isolated verification · 30 December 2026

Phase 3.8.1 was published on `feature-SatyamPal` at `99ca96482eb4778c8adbdcda83bd0dd0dd73841f`. Its dated evidence below describes earlier observations. Medicine 3’s version discrepancy and the historical cause remain unresolved. No new development data was read or changed.

The local ADMIN GET uses the existing ordered repository, shared pagination and movement DTO. A read-only repeatable-read transaction covers existence, content and count. The two-actor test observed three SELECTs, including the count, with no association loads. EXPLAIN used `ix_movements_medicine_time` in a backward index scan on the fixture. Coordinated tests verified an uncommitted insert stayed invisible and a commit between content and count did not split the snapshot. Offsets can shift across requests.

| Archived verification | Passed | Suites |
|---|---:|---:|
| Controller and service | 78/78 | 2 |
| Focused | 564/564 | 29 |
| Concurrency plus history | 49/49 | 6 |
| Regression | 797/797 | 48 |
| Independent packaging | 797/797 | 48 |

All five Maven commands exited 0 with no failures, errors or skips. The 749-test baseline grew by 48 tests and one suite. The adjustment OpenAPI test was renamed and the authorization probe cases now use real handlers. Four separate three-test bootstraps on disposable MySQL 8.0.44 verified Flyway V1–V4 and are excluded from these totals.

Verified Java 17 JAR `backend/target/medicare-3.8.2-verified.jar` (64,516,026 bytes, SHA-256 `039EEFEA20A76EB7C5809E1B539C3418A183815FBFD5196863D4C5EB206A6B65`). The isolated runtime passed 43/43 application API status checks. The archive contains 39 sanitized request/response records and status-only evidence for four authentication calls (two registrations and two logins). Zero requests remain unexplained. Isolated SQL snapshots matched before and after reads. OpenAPI documented 16 operations on 14 paths and Swagger rendered all 16. Evidence is under `backend/target/evidence/382/`, runtime attempt `679a11d2aae449beaaf9658fff1281ba`. Only isolated resources were stopped and removed. Development verification followed separately. Phase 3.8.3 has not started.

## Phase 3.8.1 final acceptance · 30 December 2026

**DEVELOPMENT ACCEPTED BY USER — LOCAL IMPLEMENTATION COMPLETE — COMMIT AND PUBLICATION PENDING**

- **Independent evidence.** Archived reports confirm 75 unit, 516 focused and 43 concurrency checks passed. Regression and independent packaging each passed 749/749 across 47 suites with zero failures, errors or skips. The archive records 33/33 isolated HTTP checks, 5/5 rollback cases and 15/15 Swagger operations. All 110 source hashes matched. The earlier public GET returned 200 for medicine 4 with `inStock=false` and hid stock and version.
- **Workbench screenshots reviewed by ChatGPT, as reported by the user.** At 2026-12-30 00:55:19.684744 the database was `medicare`, server UUID `f3e90ce5-96f7-11f0-b946-a841f419d5f3`, port 3306, connection 130, autocommit 1. Medicine 4 audit IDs 23–30 showed one creation, two increases and five decreases. All eight had valid actors, SUCCESS outcomes, correlation IDs and timestamps.
- **User-confirmed results.** Medicines 1, 3 and 4 were active with stock 0. Their respective versions were 8, 0 and 7, movement counts 0, 0 and 7, and audit counts 13, 1 and 8. The authorized recovery deltas −109, −1, −9 and −1 produced stocks 11, 10, 1 and 0 at versions 4–7. The user confirmed the seven balances recorded below, with +125 and −125 netting to zero. All three admin searches for `MC381 Manual Inventory Fixture` returned 200. The unfiltered result showed ID 4 active at stock 0 and version 7. The low-stock filter included it when true and returned an empty list when false.
- **Limits.** Raw recovery POST and admin GET bodies, the full medicine grid and raw ledger were unavailable. Codex did not independently capture the screenshots or privileged results. The public GET and audit screenshot support recovery. Acceptance leaves the historical cause and medicine 3 discrepancy unresolved. No implementation defect was established. Phase 3.8.2 (Inventory Movement History API) has not started.

## Phase 3.8.1 recovery reconciliation (earlier snapshot) · 30 December 2026

**Development acceptance remains pending.** The original 33 user-confirmed Postman checks did not reconcile with development SQL. Medicine 1 was reported at stock 0, version 8, active, with 13 audits. Medicine 3 was active at stock 0, version 0, price 100.00 and one audit, versus historical version 7, price 150.00, inactive and ten audits. Medicine 4 (`MC381-MANUAL-001`) had stock 120, version 3, four audits and three movements (+100, +25, −5). The user reports binary log findings consistent with that earlier state. The prior Codex inspection stopped at index access denial. Historical Postman responses were unavailable for independent review. No implementation defect was established. The historical cause remains unresolved.

The user subsequently authorized and confirmed four recovery adjustments (−109, −1, −9, −1). Response bodies were not supplied. Expected balances across all seven adjustments are 100, 125, 120, 11, 10, 1 and 0 (+125 and −125 net to zero). Expected final state is active, stock 0, version 7 and eight successful medicine audits (one creation, two increases, five decreases). These are reconciliation targets.

At 00:33 IST, fresh public GET /api/v1/medicines/4 returned 200 for the correct SKU with `inStock=false` and no stock or version fields. GET /v3/api-docs returned 200 with 15 operations. No authorized SQL connection or administrator token was available. Exact state, ledger, audits, unchanged medicines 1 and 3 and admin low-stock filters remain unverified. Archived test reports were rechecked without a rerun. See local evidence under `backend/target/evidence/381/recovery-reconciliation-20261230-003355/`. Phase 3.8.2 has not started.

## Phase 3.8.1 · 29 December 2026

The user approved the 48 planning decisions and 17-file scope. ADMIN-only POST /api/v1/admin/medicines/{id}/adjustments applies a signed whole-pack delta with a mandatory reason and expected version. A medicine write lock serializes inventory and metadata edits. Stock, one immutable movement and one directional audit commit together. The existing schema supports this operation. See the [contract and replay limits](06-api-documentation.md) and [security rules](07-security-rules.md).

| New isolated verification | Tests passed | Suites |
|---|---:|---:|
| Domain, controller and service | 75/75 | 4 |
| Focused inventory and catalog | 516/516 | 28 |
| Concurrency | 43/43 | 5 |
| Full backend regression | 749/749 | 47 |
| Independent packaging | 749/749 | 47 |

Final Maven runs exited 0 with zero failures, errors or skips. Fresh XML matched Maven summaries. Each isolated Flyway V1–V4 bootstrap ran three checks separately. The accepted 3.7.3 baseline was 682 tests in 43 suites. Tests exercised ledger continuity, persisted timestamp precision, five rollback cases, 14 new concurrency cases with MySQL NOWAIT checks where applicable and catalog visibility at 0, 1, 10 and 11 packs.

The first focused run had five failures in 516 tests. A targeted reproduction confirmed Hibernate rejected a WRITE lock while refreshing a newly inserted immutable movement. The service now selects only the stored timestamp. The commit-failure test also confirms that its before-commit callback ran. Failed attempts remain archived.

The verified JAR at `backend/target/medicare-3.8.1-verified.jar` is 64,514,418 bytes, SHA-256 `A2664C0982C326C4D6E76A0B68657F79101217D0472436ACE8E932410CBAF6EA`. On loopback port 49932, 33/33 packaged HTTP checks passed. Independent SQL reads verified balances, actors, timestamps, correlations and audit directions. OpenAPI and Chrome-rendered Swagger showed 15 operations (7 GET, 6 POST, 2 PATCH).

Evidence under `backend/target/evidence/381/` uses attempt `e1c16ed8e48345efb636cd88367244d5` for stage 01, `fcaa19db3f614ab4a3297e604f9e4768` for 02–04, `ab828bda749347f9a4536e5ba7b8cf9f` for 05–06, `2463c48c003d4bea93101fbd118f4ca4` for 07–08 and `f16621280d204f58afa934d602e03e2d` for 09–10. Retain separate logs, reports and hashes. User development checks must use a fresh MC381-MANUAL- SKU and verify its ID and SKU together before every adjustment. Phase 3.8.2 has not started.

## Phase 3.7.3 · 29 December 2026

The user approved 28 decisions for ADMIN-only `PATCH /api/v1/admin/medicines/{id}` and expanded the scope from 15 to 16 files after inspection showed that `updateDetails()` strips omitted historical text and private keys. The new `Medicine.patchDetails()` validates all supplied details before assignment and preserves omitted values exactly. Constructor and full-update semantics remain intact. See the [contract](06-api-documentation.md) and [locking and audit rules](07-security-rules.md).

Check the expected version under a medicine write lock before locking and rechecking the target for any move or final active state. Preserve SKU, stock and private image key. Current no-ops return 200 without writing. Stale versions conflict. Flush once, then commit changed metadata, price and activity audits in order with the medicine. No adjustment, migration, dependency or security configuration changes.

| Final isolated run | Tests | Suites |
|---|---:|---:|
| Controller and service | 128/128 | 2 |
| Focused catalog, authorization and OpenAPI | 441/441 | 23 |
| Concurrency | 29/29 | 4 |
| Full regression | 682/682 | 43 |
| Independent package | 682/682 | 43 |

All five runs exited 0 with zero failures, errors or skips. Maven summaries matched complete Surefire XML. The increase over 606/41 is 76 tests and two suites. Separate three-test Flyway V1–V4 bootstraps are excluded. SQL checks covered versioned writes, no-ops and MySQL NOWAIT error 3572 on distinct connections. Integration tests covered historical values, rollback at each audit position and before commit.

Evidence is under `backend/target/evidence/373/`. Stages 01–04 use `f6fd5c84bb7540008299137067496db8`, 05–06 use `e9457aa9c7904fe99551d985f7276f8c`, 07–08 use `9ab88f11f6cb4d00971324abf0e455fa` and 09–10 use `a254c1f1bc1742329dc836d9c7a00c56`. The focused, regression and packaging source manifests match. `backend/target/medicare-3.7.3-verified.jar` is 64,501,623 bytes, SHA-256 `fcdbcd0dd999f16d2afc66029b27e3834fe813bc885b9faa39a06a4c601e4509`.

Earlier attempts are retained. Corrected a workspace path and PowerShell quoting before Maven execution. First unit run passed 123 tests but the archive wrapper failed comparing summaries. The original numeric Maven exit was lost. XML and log totals were reconciled separately and a clean rerun passed. The first focused run had one failure in 430 when an authorization test deactivated the shared public fixture. A dedicated fixture fixed the interference. The first HTTP client attempted a GET with a body. The next attempt compared Windows multi-row MySQL output with LF-only text. After normalizing client output line endings, an out-of-range fixture ID correctly returned 400. Separated overflow from the valid missing ID and repeated on fresh MySQL.

The verified JAR on loopback port 49715 passed 36/36 isolated HTTP checks with synthetic users and fixtures. Isolated SQL confirmed version 5 after five edits, preserved SKU, stock and private key across PATCH, no-op timestamps, unchanged category versions, zero movements and correlated ordered audits. OpenAPI and Chrome-rendered Swagger showed 14 operations (7 GET, 5 POST, 2 PATCH). Task-owned application and MySQL listeners were closed.

### Manual verification and fixture recovery

Production and test source reviews are complete. Functional verification was accepted based on the retained automated evidence above, the directly reviewed recovery evidence below and user confirmation of 33/33 Postman cases and 9/9 final MySQL checks. The complete raw final Postman responses and SQL outputs were not independently reviewed. Previous verified JARs and historical evidence were preserved.

**Medicine 1** (`TEST-MED-372-001`) was accidentally selected instead of medicine 3 during initial manual PATCH testing. Its version rose from 0 to 7, generating nine update audit events. The user explicitly approved restoration via the existing PATCH API. The exact original pack and description were unavailable, so the user approved replacement values. The correction restored Paracetamol 650mg in category 1 at price 35.50, stock 0, active true and requiresPrescription false. It advanced the version to 8 and preserved the audit and version history.

The restoration response, a subsequent independent GET response and restoration audit rows 20, 21 and 22 were directly reviewed. All three rows shared correlation ID `b74f8976-17b9-4b1a-8cb6-68accea92779`. A temporary discrepancy in database visibility resolved when the MySQL medicine state subsequently matched the API. The cause remains undetermined. No production implementation defect was established. The user confirmed the expected 13 total audits for medicine 1.

**Medicine 3** (`TEST-MED-373-001`) was the intended fixture. The manual PATCH and related checks were repeated against it. The user confirmed final version 7, price 150.00, category 3, stock 0, active false, requiresPrescription true, image key NULL, 10 audits and zero inventory movements. The expected audit breakdown is one `MEDICINE_CREATED`, four `MEDICINE_METADATA_UPDATED`, two `MEDICINE_PRICE_CHANGED`, one `MEDICINE_ACTIVATED` and two `MEDICINE_DEACTIVATED`.

Phase 3.7.3 was subsequently committed and pushed to the feature branch at `c98608e`.

## Phase 3.7.2 verification · 29 December 2026

The initial controller and service run passed 87 tests. The first seven-suite run had one failure and one error in 193 tests, with no skips. The 201 OpenAPI response lacked the expected JSON schema reference and a service test nested Mockito stubbing. Declaring the response content explicitly and constructing the test fixture before stubbing resolved both. The rerun passed **193/193** (82 controller, 6 service, 10 creation integration, 8 concurrency, 4 listing, 73 authorization and 10 OpenAPI).

Fresh Surefire reports showed **606/606 across 41 suites** in both the full test run and the independent Maven package run, up from 540 across 39. Both exited 0 with zero failures, errors or skips. Each disposable MySQL 8.0.44 instance used loopback, a verified UUID, port and data directory and a schema-restricted account. The five ports were 57451, 59991, 58919, 49701 and 57797. Flyway applied V1–V4 before each run. Three setup checks per instance were excluded from totals. History, tables, SKU collation and constraints were checked.

Concurrent requests exercised exact, case-variant and cross-category duplicate SKUs, distinct SKUs, and audit failure with a competing insert. Both creation and deactivation held the category lock in separate orderings. The competing transaction observed MySQL NOWAIT error 3572 before its blocking read. Rolled-back creation allowed deactivation. Independent reads confirmed rollback after a flushed insert for actor resolution failure, an audit foreign-key failure and a constraint violation during commit. No inventory movement was created.

A PowerShell syntax error stopped the first packaging command before execution. The corrected isolated build matched SHA-256 hashes of 101 source, resource and POM files before and after packaging. Executable `backend/target/medicare-3.7.2-verified.jar` is 64,495,156 bytes with SHA-256 `7450b82ba6755c15e50732cdd7b15f66a510abfada73e0600ec5a9304fc2a052`. All four prior JAR hashes were unchanged.

On loopback port 58765 the packaged backend returned 401 anonymously, 403 for CUSTOMER and 201 for ADMIN with 14 fields, one correctly correlated creation audit and zero movements. Location resolved to public detail with inStock false. Both admin lists included the medicine. Duplicate SKU and inactive category returned 409, missing category 404, invalid price and injected stock or imageKey 400, and unsupported content 415. OpenAPI exposed GET and POST and Chrome rendered all 13 operations. Temporary database, build and browser directories and owned listeners were cleaned up. No development database changes occurred.

Pre-commit inspection confirmed the recorded JAR size and SHA-256. The user started the verified JAR on port 8080. A read-only OpenAPI check found 13 operations, including GET and POST on `/api/v1/admin/medicines`, with eight required creation fields and 14 response fields. Review of all three production and six test files found no blocking defects. The OpenAPI price test checks only for `[0-9]` in the pattern, leaving the complete expression unasserted. This is a non-blocking test limitation.

The user confirmed **18/18** development checks covering administrator login and identity, 15 Postman status checks and the database milestone. Customer login also returned 200. Duplicate SKU and inactive category both returned 409 on retest. Development response bodies were not independently reviewed.

The user confirmed **9/9** database checks. Exactly one medicine matched SKU `TEST-MED-372-001`, with stock 0, active 1, version 0 and a null image key. Its successful MEDICINE_CREATED audit targeted the created ID. It had no inventory movements, and rejected requests added no medicines. Raw SQL rows were not supplied and no development database access occurred during finalization.

Retained Maven logs in `backend/target/` confirm the corrected focused, full and package totals above. In `surefire-reports/`, 40 full-run XML files from 14:08:53–14:10:33 account for 598 passing tests. The 14:14:25 listing XML covers three runtime setup checks and superseded the eight-test listing report. Separate focused and packaging XML sets are unavailable. Complete totals cannot be reconstructed from retained XML alone. On 29 December 2026, the user explicitly accepted the retained Maven logs and partial Surefire XML evidence. No additional regression run was authorized or performed. Evidence acceptance is complete. The subsequent feature commit and push are recorded below.

## Medicine search regression verification · 29 December 2026

The five selected cases were committed as `c4df5ac` and pushed to `origin/feature-SatyamPal`. Before this tracker update, local and remote feature branches matched at that commit. Both `main` and `origin/main` remained at `a123e70`. The user confirmed via a GitHub screenshot that PR #1 was closed without merging and an acknowledgment comment was posted. Ankur’s branch was preserved at `5dd1d0e`.

The merge preview for Ankur’s PR #1 (`5dd1d0e`) produced conflict markers in five of seven files. We retained the existing production implementation and adapted five cases from Ankur’s independent filter and literal-character tests. The test diff added 34 lines across two files with no deletions. Production code, API contracts, security, dependencies and migrations remain unchanged.

- `MedicineControllerTest.java` verifies search-only delegation with Unicode whitespace normalization and category-only delegation. Each case checks pagination and passes the omitted filter as null.
- `MedicineListingIntegrationTest.java` verifies literal backslash, underscore and percent searches. Each case checks the exact returned ID and filtered totals against an active competitor and an inactive match.

Focused tests passed **37/37** (29 controller and 8 listing integration). The first full run reported 54 errors across five existing suites that disable Flyway and require a pre-migrated schema. On a fresh disposable MySQL instance, a Flyway-enabled listing test applied V1–V4 before the full rerun. Fresh Surefire reports confirmed **540/540 passed across 39 suites** with zero failures, errors or skips, up from 535. The three setup checks are excluded from this total.

The focused and final full runs used separate loopback MySQL 8.0.44 instances with verified server UUIDs, ports and data directories. Test accounts were restricted to `medicare_test`. Cleanup checks found no remaining temporary data directories or listeners on any of the six ports used. The development database was untouched.

## Phase 3.7.1 verification · 28 December 2026

Focused runs passed 74 controller and service tests, 73 catalog authorization tests, 14 listing and detail integration tests and 9 OpenAPI tests. The full isolated Maven package run passed 535/535 across 39 fresh Surefire reports, including the previous 489 tests. All runs returned zero with no failures, errors or skips.

Two independent disposable MySQL 8.0.44 instances used loopback ports 46023 and 47717, verified UUIDs, restricted accounts, foreign keys and the medicare_test schema. Flyway V1–V4 succeeded and Hibernate validated five entities. A Hibernate statement inspector observed one content query with category fetch and one count without that join for three of four matching rows, with zero standalone category queries. This measures query shape on synthetic data only. Large-scale literal search cost remains unmeasured.

The packaged backend on loopback port 20275 returned 401 anonymously, 403 for CUSTOMER, 200 for ADMIN including empty results and 400 for invalid parameters. Search, category, activity, low-stock boundaries and complement, public visibility, OpenAPI JSON and Chrome-rendered Swagger UI passed. Fresh snapshots of medicines, categories, inventory movements and audit events were unchanged after valid and invalid reads.

Verified executable `backend/target/medicare-3.7.1-verified.jar` has SHA-256 `6894439351DC5B3DB02FB77A12D0F3E29ACD46D34C777783B1FE0EF7B030E13E`. Temporary servers, listeners, build directory and disposable resources were cleaned up. During isolated verification, the development backend remained PID 26188 on port 8080 using 3.6.3. All three original JAR hashes were unchanged. No development database access occurred.

The JAR SHA-256 matched the implementation report. Production source review found no blocking defects. The user confirmed the development backend restarted successfully with `medicare-3.7.1-verified.jar`, Swagger loaded, ADMIN login and role verification succeeded, and the default listing worked. All 18 manual Postman checks for filtering, validation and authorization passed according to the user.

The user reported local MySQL counts of 0 medicines, 3 categories, 0 inventory_movements and 8 audit_events. These counts match the expected state but cannot independently establish that no mutations occurred. With no local medicine records, isolated integration tests verified filtering on populated data.

## Phase 3.6.3 verification · 28 December 2026

Focused runs passed 58 controller, 12 service, 73 authorization, 8 update integration, 4 update concurrency, 6 creation integration, 1 listing integration and 8 OpenAPI tests. After correcting missing IDs in unit fixtures, the isolated Maven package run passed **489/489 across 36 fresh reports**, exit 0 with no failures, errors or skips. SHA-256 checks verified copied sources and POM. Disposable loopback MySQL 8.0.44 passed FK checks, Flyway V1–V4 and Hibernate validation of five entities.

Competing transactions reached the UPDATE boundary before either write. Same-version and duplicate-name races each committed one winner. Deactivation loads the category under a write lock first, checks the expected version and reads active references without locking medicine rows. Transaction-local READ_COMMITTED observed a medicine committed after an earlier read. A NOWAIT conflict proved the category lock was held during the reference check. Test-only medicine writers exercised both orderings. Production medicine writers must still adopt this protocol. Failure of either audit insert rolled back the edit and any earlier event.

The isolated executable returned the documented PATCH results and Chrome rendered the Swagger operation. A blocked edit preserved positive stock and an existing movement. Temporary servers and build directory were removed. The development listener and both original JAR hashes were unchanged. The verified executable is `backend/target/medicare-3.6.3-verified.jar`. Manual development testing remains pending approval.

## Phase 3.6.2 verification · 28 December 2026

Focused runs passed 7 service, 30 controller, 69 authorization, 6 creation integration, 1 concurrency, 1 listing integration and 7 OpenAPI tests. The first Maven run passed all tests but failed during packaging. A separate build with SHA-256 verified source and POM copies passed Maven package with **439/439 across 34 fresh Surefire reports**, exit 0 and zero failures, errors or skips. Disposable MySQL 8.0.44 ran Flyway V1–V4 and Hibernate validation.

Concurrent HTTP requests produced one 201 and one 409 with one category and one success event. An invalid audit actor forced rollback. Packaged HTTP checks verified 401, 403, 201, 409 and 400, one correlated audit and no Location header. Chrome rendered the Swagger creation operation. Disposable environments were removed.

## Phase 3.6.1 verification · 28 December 2026

Focused runs passed 3 service, 18 controller, 69 authorization, 1 administrative category integration and 6 OpenAPI tests. Maven package passed **415/415 across 32 fresh Surefire reports** with exit code 0 and no failures, errors or skips. Disposable MySQL 8.0.44 passed Flyway V1–V4 and Hibernate validation for five entities.

HTTP tests verified ADMIN access, customer denial, anonymous and invalid bearer rejection, ordered pages for both activity states and unchanged category data and audit count. The isolated packaged application returned 401 for anonymous access and 200 for public listings. Chrome rendered the new Swagger operation. Both disposable environments were cleaned up.

## Phase 3.5.4 verification · 27 December 2026

Focused runs passed 6 medicine service, 27 controller, 68 catalog authorization, 4 detail, 5 listing and 5 OpenAPI tests. The Maven package run passed **391/391 across 29 fresh reports**, exit code 0, zero failures, errors or skips. Disposable MySQL 8.0.44 passed Flyway V1–V4 and Hibernate validation for five entities.

The packaged application returned 200 for active synthetic medicines with and without stock, 404 for missing and inactive records and 400 for zero and numeric overflow. OpenAPI documented eight paths and Chrome rendered Swagger UI with the detail operation. Both isolated environments were removed.

## Phase 3.5.3 verification · 27 December 2026

Focused runs passed 23 controller, 3 service, 66 authorization, 5 medicine integration and 4 OpenAPI tests. Synthetic MySQL data verified case-insensitive name and manufacturer matches, literal wildcard characters, combined filters, inactive exclusion, stable ties, filtered counts and empty pages. Invalid filters returned correlated 400 responses.

Maven package passed **377/377 tests across 28 fresh reports**, zero failures, errors or skips, exit code 0. Disposable MySQL 8.0.44 passed V1–V4 and Hibernate validation. The packaged application returned 200 for six anonymous listing requests on a separate empty schema. OpenAPI exposed both filters and Chrome rendered Swagger UI. Both disposable environments were cleaned up.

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
| 2026-12-27 | Phase 3.5.3 | Medicine search, category filtering and Swagger verification passed. | Await separate approval for further work. |
| 2026-12-27 | Phase 3.5.4 | Public medicine detail verified with isolated HTTP, Swagger and full regression. | Await separate approval for further work. |
| 2026-12-28 | Phase 3.6.1 | Admin category listing verified with isolated HTTP, Swagger and full regression. | Await separate approval for further work. |
| 2026-12-28 | Phase 3.6.2 | Admin category creation verified with audit, rollback, concurrency, HTTP, Swagger and full regression. | Await separate approval for further work. |
| 2026-12-28 | Phase 3.6.3 | Category PATCH verified with concurrent transactions, rollback, isolated HTTP and Swagger. | Await separate approval. |
| 2026-12-28 | Phase 3.7.1 | Admin medicine listing complete. Regression passed 535/535 across 39 suites. The user confirmed all 18 manual Postman checks. | Committed as `8b59757` and merged through PR #2 at `a123e70`. |
| 2026-12-29 | PR #1 review and medicine search regression tests | Adapted five cases from Ankur’s `5dd1d0e`. Focused tests passed 37/37 and full regression passed 540/540 across 39 suites after schema initialization. | Pushed `c4df5ac` to the feature branch. PR #1 closed without merging. Ankur’s contribution was acknowledged and his branch preserved. |
| 2026-12-29 | Phase 3.7.2 preparation | Documentation reconciliation and read-only inspection approved for admin medicine creation. | Await separate approval for production implementation. |
| 2026-12-29 | Phase 3.7.2 implementation approved | Implemented admin medicine creation. Focused 193/193, full regression and packaging each 606/606. Isolated HTTP, database and Swagger checks passed. | Await user review, manual development checks and approval before committing or proceeding. |
| 2026-12-29 | Phase 3.7.2 documentation finalization and pre-commit inspection | Source reviews complete. User confirmed 18/18 manual and 9/9 database checks. JAR integrity and live OpenAPI verified. Maven logs corroborate complete runs, with partial XML retained. | Await evidence acceptance or separate rerun authorization and local commit approval. |
| 2026-12-29 | Phase 3.7.2 evidence acceptance and final repository inspection | The user accepted the retained Maven logs and partial Surefire XML evidence. Corrected the status in `AGENTS.md`, `docs/08-development-phases.md` and `README.md`. The user approved including the README, expanding the proposed commit from 14 to 15 files. | Evidence accepted. |
| 2026-12-29 | Phase 3.7.2 publication | Pushed `fb74bbe` and verified feature synchronization. | Main unchanged. |
| 2026-12-29 | Phase 3.7.3 local implementation | Approved preservation fix, strict PATCH and atomic audits. Full regression and packaging each passed 682/682. Packaged HTTP, SQL and Swagger checks passed. | Isolated checks passed. |
| 2026-12-29 | Phase 3.7.3 recovery and acceptance | Corrected medicine 1 via approved PATCH, preserved history and repeated checks on medicine 3. Source reviews complete. User confirmed Postman 33/33 and MySQL 9/9. | Functional verification accepted. Published at `c98608e`. |
| 2026-12-29 | Phase 3.8.0 planning and 3.8.1 implementation | Approved signed adjustments with atomic inventory and audit writes. Isolated verification passed. | Pending source review, user development checks and separate Git approval. |
| 2026-12-30 | Phase 3.8.1 recovery reconciliation | User confirmed four recovery adjustments. Public availability and 15 OpenAPI operations verified. | Historical cause unresolved. Await SQL and authenticated GET reconciliation before acceptance. |
| 2026-12-30 | Phase 3.8.1 development accepted by user | Local implementation complete. Evidence limits and historical discrepancy retained. | Commit and publication require separate approval. Phase 3.8.2 not started. |
| 2026-12-30 | Phase 3.8.1 publication verified | Feature branch and local HEAD matched `99ca964`. | Previous evidence limitations retained. |
| 2026-12-30 | Phase 3.8.2 movement history | Local implementation and isolated verification complete. | Await development acceptance, commit and publication. |
| 2026-12-30 | PR #4 baseline correction | Verified `origin/main` at `1ecaf002b67eec840f800dddd47f70348ff64ebf` with 14 operations. The earlier 12-operation baseline at `a123e70` still describes local `main`. | Feature HEAD remains at 15 operations. The isolated 16-operation build includes the unpublished history GET. |
| 2026-12-30 | Phase 3.8.2 development accepted | User confirmed 15/15 Postman checks. Inspected medicine state, movement rows and audit counts showed no observed changes. | Commit and publication pending. Formal Phase 3 closure awaits separate approval. |
| 2026-12-30 | Phase 3.8.2 publication | Movement history followed stock adjustments (`99ca964`) on `feature-SatyamPal`. Published feature HEAD was `6b30c05`. | PR #5 merged both into main at `6ddf3b2` (first parent `1ecaf00`, second parent `6b30c05`). |
| 2026-12-30 | Phase 3.8.3 read-only reconciliation | Verified both inventory commits as ancestors of published main and identical feature and main trees before documentation closure. | The user formally accepted the backend with L01–L15 retained. |
| 2026-12-30 | Main synchronization and documentation | Local main advanced by fast-forward only from `a123e70` to `6ddf3b2`, ahead/behind 0/0 against `origin/main`. | Created `docs/phase-3-backend-closure` from synchronized main for review. |
| 2026-12-30 | Phase 4 Shopping Cart implementation and integration | Original regression 504/504; integrated regression 915/915; executable packaging and focused Swagger verification passed. | Backend committed at b182d53. Publication pending. Angular Cart screens and end-to-end acceptance remain pending. |

For each subsequent change record date, phase, affected features, checks and results, open issues and next action. Mark Verified only with evidence against the [phase exit criteria](08-development-phases.md).
