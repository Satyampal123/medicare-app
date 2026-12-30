# MediCare contributor instructions

Read this file first for every task. Check the [tracker](docs/09-progress-tracker.md) and [phase plan](docs/08-development-phases.md) before choosing work.

## Current boundary

**Phase 3 backend APIs complete, verified, accepted and published.** The user formally accepted all 11/11 (100%) Catalog and Inventory operations published to GitHub main. Full regression and independent packaging each passed 797/797 tests across 48 suites.

Angular customer catalog and administrative catalog and inventory screens, end-to-end workflow acceptance and production release readiness remain pending. Ankur owns Phase 4 Shopping Cart. The user intends to work next on Phase 5 Prescription Management. Detailed planning and implementation each require separate approval.

Phase 3.8.3 reconciliation is complete. PR #5 merged stock adjustments (`99ca964`) and movement history (`6b30c05`) into main at `6ddf3b2`.

Phase 3.8.2 provides ADMIN-only `GET /api/v1/admin/medicines/{id}/movements`. Keep a read-only repeatable-read snapshot, newest first by timestamp then ID. Preserve inactive records and stored balances. Never lock for writes or audit this read.

Phase 3.8.1 was published on `feature-SatyamPal` at `99ca964` with ADMIN-only `POST /api/v1/admin/medicines/{id}/adjustments`. Lock the medicine, check version and validate signed whole-pack changes with widened arithmetic. Keep stock in 0–2147483647. Allow both directions regardless of medicine or category activity. Commit stock, one ADJUSTMENT movement and the corresponding stock audit together. Preserve the ledger and never retry automatically. See the tracker for verification status.

Phase 3.7.3 published ADMIN-only `PATCH /api/v1/admin/medicines/{id}`. Lock the medicine and check version before locking the target for reassignment or a final active state. Use `patchDetails()` for supplied details only. Preserve omitted values, SKU, stock and private image key. Flush once and audit changed metadata, price and activity in order within one transaction. Current no-ops never write. Implementation, production and test reviews and accepted functional verification are complete. Published at `c98608e` on `feature-SatyamPal`. PR #4 merged Phases 3.7.2 and 3.7.3 into main at `1ecaf00`.

Phase 3.7.2 implemented ADMIN-only `POST /api/v1/admin/medicines` on 29 December 2026. Automated and isolated runtime checks passed. Production and test source reviews are complete. The user confirmed 18/18 manual checks and 9/9 development database checks. Functional verification is complete. The user accepted the retained Maven logs and partial Surefire XML evidence. Commit `fb74bbe` was pushed to `feature-SatyamPal`. Preserve the strict eight-field contract, global SKU uniqueness, private null image key and atomic MEDICINE_CREATED audit. Create active medicines at stock and version zero without a movement. Initial inventory requires a separate adjustment. Further work requires separate approval.

Phase 3.7.1 verified ADMIN-only `GET /api/v1/admin/medicines` on 28 December 2026. Include both activity states and inactive categories by default. Support only `q`, `categoryId`, `active`, `lowStock`, `page` and `size`. Keep image keys private and image URLs null. Share literal search, category matching and conditional fetches through `MedicineSpecifications`. Keep the public active-only restriction explicit. Admin listing must never write data or audit events.

As of 28 December 2026, Phases 3.6.1–3.6.3 verified ADMIN-only category listing, creation and PATCH updates. Keep listings read-only. Category creation and edits must commit or roll back with their corresponding audit events. See the [tracker](docs/09-progress-tracker.md) for regression evidence and remaining work.

Preserve the expected-version check and category write lock for deactivation. Medicine creation, activation and reassignment must lock and recheck the target category before establishing an active reference. Lock existing medicines before categories when both are needed. See [architecture](docs/02-architecture.md).

Phases 3.5.1–3.5.4 verified public category and medicine listings, combined `q` and `categoryId` filters and active medicine details. Preserve shared pagination and ascending name and ID ordering. Keep image keys private and return a null image URL. Wait for separate explicit approval before starting any later work. Roadmap entries and reserved API routes do not authorize implementation.

Preserve existing accounts and Flyway V1. Verify a backup and test the upgrade on isolated MySQL before applying migrations locally. Use the disposable MySQL test procedure and `IsolatedMySqlInitializer` for database-backed tests. Never run them against the development database. Stop if isolation cannot be verified.

## Working agreement

1. Inspect existing files and local changes. Preserve unrelated work. Read [requirements](docs/01-project-requirements.md) and [architecture](docs/02-architecture.md).
2. Check the [schema](docs/03-database-design.md), [API contract](docs/06-api-documentation.md) and [security rules](docs/07-security-rules.md) together before changing behavior. Resolve conflicting decisions with the user. Keep all affected documents in sync.
3. Follow the [backend](docs/04-backend-guidelines.md) and [frontend](docs/05-frontend-guidelines.md) guides. Keep Java 17, Spring Boot 4.x, Maven, MySQL 8 and Angular 17. Use plain CSS3 exclusively. No Tailwind, Bootstrap, Angular Material, preprocessors or UI kits.
4. Keep business rules and authorization on the server. Never trust submitted roles, prices, owners, stock or review outcomes from customers. Preserve order history and private prescription storage. Use synthetic fixtures only.
5. Add success, failure and permission tests with each feature. Exercise MySQL transactions for stock changes. Run applicable tests and builds from the relevant project directory once available. Never run destructive migration tests against shared data.
6. Update the tracker with actual results and blockers. Report files changed, checks run, skipped checks and remaining risks. Never mark unverified work complete. Update README setup instructions when actual commands exist.
