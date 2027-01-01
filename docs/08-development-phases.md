# 08 · Development phases

## Status on 30 December 2026
**Phase 4 Shopping Cart backend complete and locally verified in the integration worktree.** All three Cart APIs are implemented. Integrated regression passed 915/915 tests with zero failures, errors or skips. Executable JAR packaging and focused isolated Swagger verification passed. Backend commit b182d53 is complete. Publication remains pending. Angular Cart screens and end-to-end acceptance remain pending.

**Phase 3 backend APIs complete, verified, accepted and published.** The user formally accepted all 11/11 (100%) Catalog and Inventory operations published to GitHub main. Full regression and independent packaging each passed 797/797 tests across 48 suites. See the [progress tracker](09-progress-tracker.md) for evidence and limitations.

| Status | Scope |
|---|---|
| Completed and verified | Foundation, identity, pre-flight and migrations through V4. Phase 3.3 added the category, medicine, inventory movement and audit event entities and repositories. |
| Verified backend infrastructure | Shared API errors, request correlation, catalog authorization rules and audit infrastructure through Phase 3.4.6.5. The audit writer and a category change committed or rolled back together in integration tests. |
| Catalog transactions | Category creation, category updates and medicine creation and editing use the audit writer. Creation, activation and reassignment must lock the target category and recheck activity, acquiring any existing medicine locks first. |
| Full-stack Phase 3 · Pending | Angular customer catalog and administrative catalog and inventory screens, end-to-end workflow acceptance and production release readiness remain pending. C2–C3 and A2–A3 retain their original exit criteria. |
| Phase 3.7.2 · Admin medicine creation | ADMIN-only POST creates an active medicine with zero stock and an atomic audit. Automated regression, isolated packaged HTTP and Swagger checks, source review and user-confirmed development verification passed. The user accepted the retained Maven logs and partial Surefire XML evidence. Functional verification is complete. Pushed as `fb74bbe` to `feature-SatyamPal`. PR #4 merged this into main at `1ecaf00`. |
| Phase 3.7.3 · Admin medicine editing, activation and deactivation | Implementation and production and test reviews complete. Functional verification accepted, including user-confirmed Postman 33/33 and MySQL 9/9. Published to `feature-SatyamPal` at `c98608e`. PR #4 merged this into main at `1ecaf00`. |
| Phase 3.8.1 · Administrator stock adjustments | ADMIN POST with signed deltas, expected version and atomic ledger and audit writes. Local implementation complete and development accepted by the user on 30 December 2026. PR #5 merged `99ca964` into main. |
| Phase 3.8.2 · Inventory movement history | ADMIN GET. Isolated verification passed. The user accepted development on 30 December 2026 after confirming 15/15 Postman checks. PR #5 merged `6b30c05` into main. |
| Phase 3.8.3 · Final reconciliation | Complete. The user accepted all Phase 3 backend subphases and the historical Phase 3.6.3 manual verification gap. |
| Phase 3.7.1 · Admin medicine listing | Verified read-only ADMIN listing, activity and low-stock filters, shared search and category matching, pagination and image privacy. |
| Phase 3.6.3 · Admin category editing and activation | Verified unified PATCH with expected version, active medicine protection and atomic audit. |
| Phase 3.6.2 · Admin category creation | Verified ADMIN-only POST /api/v1/admin/categories, name validation, duplicate conflicts, concurrent requests and atomic audit recording. |
| Phase 3.6.1 · Admin category listing | Verified ADMIN-only GET /api/v1/admin/categories with optional activity filtering and stable pagination. |
| Phase 3.5.4 · Public medicine detail | Verified read-only GET /api/v1/medicines/{id}, including availability, prescription flag, description, numeric validation and identical 404 handling for inactive and missing medicines. |
| Phase 3.5.3 · Medicine search and category filtering | Verified optional case-insensitive literal name or manufacturer search combined with one category ID. Active-only results keep the same ordering, pagination and card fields. See the [API contract](06-api-documentation.md). |
| Phase 3.5.2 · Public medicine listing | Read-only `GET /api/v1/medicines` lists active medicines in ascending name and ID order. Default page 0, size 20, sizes 1–100. Return only id, categoryId, sku, name, manufacturer, pack, imageUrl (null), price (decimal string), inStock and requiresPrescription. Invalid pagination returns 400. |
| Phase 3.5.1 · Public category listing | Read-only `GET /api/v1/categories` returns active category IDs and names ordered by name then ID, both ascending. Default page 0, size 20. Accept sizes 1–100. Verify empty pages, pagination metadata, HTTP 400 for invalid input, request correlation and public access with existing JWT rules. |
| Phase 4 · Shopping Cart backend | Locally verified persistent cart, V5 migration, CUSTOMER authorization, versioned mutations, current pricing and inventory-dependent checkout eligibility. |
| Full-stack Phase 4 · Pending | Angular Cart screens and end-to-end workflow acceptance remain pending. |
| Awaiting separate approval | Git publication of Phase 4, remaining frontend work and Phases 5–8. Customer administration (A4) remains separately scoped. |

Ankur owns Phase 4 Shopping Cart and has completed local backend implementation and integration verification. Git publication and full-stack acceptance remain pending. The user intends to work next on Phase 5 Prescription Management. Detailed planning and implementation each require separate approval.

The preliminary Phase 5 handover assessment covered only `POST /api/v1/prescriptions`, `GET /api/v1/prescriptions` and `GET /api/v1/prescriptions/{id}/file`. Administrator review belongs to Phase 6. Published Flyway migrations end at V4. Phase 4 introduces V5__carts.sql in the locally verified integration worktree. Reserve V5 for Shopping Cart and coordinate subsequent migration numbering before Phase 5 implementation. A4 customer administration still needs an approved roadmap allocation.

## Roadmap and exit criteria

The table defines the evidence required to finish each phase. The [tracker](09-progress-tracker.md) records which checks have passed.

| Phase | Scope | Exit evidence |
|---|---|---|
| 0 · Planning | Project instructions and nine design documents plus README | Eleven Markdown files, working local links and preserved empty application folders |
| 1 · Foundation | Scaffold both apps, configure local proxy and MySQL placeholders | Maven compilation, Angular production build and documented setup without secrets |
| 2 · Identity | C1 and A1. Registration, JWT lifecycle, guards and restricted admin access | Role, expiry and validation tests, logout revocation and inactive account rejection |
| 3 · Catalog | C2–C3 and A2–A3. Responsive storefront, search, detail, catalog editor and inventory ledger | Combined filters, inactive records, zero stock, duplicate identifiers and concurrent adjustments tested |
| 4 · Cart | C4. Persistent cart, quantities, current prices and checkout eligibility | Cross-user isolation, stale revisions, invalid quantities and unavailable items tested |
| 5 · Files | C5. Quarantine, scanning, private downloads, cleanup and selection | Valid synthetic files succeed. Spoofed, oversized, unauthorized and unscanned files fail. |
| 6 · Placement and review | C6 and A5. Delivery form, quote confirmation, atomic placement and review queue | Requirements walkthrough through rejection and approval, last-pack contention, duplicate retry and rollback pass |
| 7 · Fulfillment | C7 and A6–A7. Tracking, history, admin transitions, dashboard and reports | Timeline and snapshots survive edits. Illegal transitions fail. Report totals match fixtures at date boundaries. |
| 8 · Release readiness | End-to-end regression, accessibility, performance, dependency review, MFA, operational and privacy controls | Document test results, restore drill, deployment rollback plan, unresolved risks and required operational sign-offs |

Use synthetic data throughout development. Record test environments, expected and observed results, and any deferred checks. A successful development build alone does not authorize deployment.

## Approval and release checkpoints

Record user approval before scaffolding and review the [Angular support risk](05-frontend-guidelines.md). Keep the requested stack unless a change is explicitly approved.

For the Phase 3.2 migration checkpoint, verify a clean install and a Phase 2 upgrade in isolated MySQL before applying V2–V4 locally. Require successful local Flyway history and unchanged users. The tracker records the completed checks and recovery.

Before production, resolve framework support, reviewer eligibility, retention and MFA including any schema and API changes. Exercise the unrestricted and mixed-cart paths, changed pack details, cleanup racing attachment and duplicate review in the relevant phase tests.
