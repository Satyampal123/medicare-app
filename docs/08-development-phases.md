# 08 · Development phases

## Status on 29 December 2026

**Phase 3 · Catalog is in progress.** Phase 3.4.6.6 verified safe HTTP 404 handling. Phases 3.5.1 and 3.5.2 verified public category and medicine listings. Phase 3.5.3 implemented and verified medicine search and category filtering. Phase 3.5.4 implemented and verified the public Medicine Detail API. Both Phase 3.5.3 and Phase 3.5.4 were formally closed with user approval on 29 December 2026. See the [progress tracker](09-progress-tracker.md) for test results, verification evidence and remaining work.

| Status | Scope |
|---|---|
| Completed and verified | Foundation, identity, pre-flight and migrations through V4. Phase 3.3 added the category, medicine, inventory movement and audit event entities and repositories. |
| Verified backend infrastructure | Shared API errors, request correlation, catalog authorization rules and audit infrastructure through Phase 3.4.6.6. The audit writer and a category change committed or rolled back together in integration tests. |
| Implemented components awaiting business integration | Domain operations, repository locking, inventory movement recording and the audit writer are available to future services. Production administrative catalog and inventory services do not yet coordinate these operations. |
| Phase 3.5.1 · Public category listing | Verified. Read-only GET /api/v1/categories returns active category IDs and names ordered by name then ID, both ascending. Default page 0, size 20. Accept sizes 1–100. Invalid pagination returns HTTP 400. Public access follows existing JWT rules. |
| Phase 3.5.2 · Public medicine listing | Verified. Read-only GET /api/v1/medicines lists active medicines in ascending name and ID order. Default page 0, size 20, sizes 1–100. Return only id, categoryId, sku, name, manufacturer, pack, imageUrl (null), price (decimal string), inStock and requiresPrescription. Invalid pagination returns HTTP 400. Search and category filtering were subsequently implemented in Phase 3.5.3. |
| Phase 3.5.3 · Medicine search and category filtering | Completed, verified and formally closed on 29 December 2026. Supports case-insensitive name and manufacturer substring search, category filtering, combined filters, stable pagination and SQL wildcard escaping. Automated regression and all five manual search verification scenarios passed. |
| Phase 3.5.4 · Public medicine detail | Completed, verified and formally closed on 29 December 2026. GET /api/v1/medicines/{id} returns active medicine details including description. Inactive and missing medicines return HTTP 404. Invalid IDs reaching controller validation return HTTP 400. Existing authorization rules remain enforced. Phase numbering and closure approved. Full backend regression passed 387/387 tests across 28 test classes. |
| Pending Catalog features | C2–C3 Angular storefront, search, filtering and medicine detail screens. A2–A3 administrative catalog editing, stock adjustments and movement history. Full browser-to-server integration and end-to-end verification remain pending. |
| Awaiting separate approval | Remaining Catalog work and Phases 4–8. Customer administration (A4) remains separately scoped. |

## Public catalog backend verification

The public catalog backend currently provides:

- `GET /api/v1/categories`
- `GET /api/v1/medicines`
- `GET /api/v1/medicines/{id}`

Public catalog APIs support anonymous, CUSTOMER and ADMIN access under the existing security rules. Invalid bearer tokens return HTTP 401.

Medicine listing supports case-insensitive substring search, category filtering, combined filters and stable pagination. Public responses exclude internal image keys, raw stock quantities and administrative fields.

Medicine detail includes the public medicine card fields and description. Inactive and nonexistent medicines return the same safe HTTP 404 response.

Negative and nonnumeric medicine ID paths are rejected by the existing deny-by-default authorization rules before controller validation. Anonymous requests to these denied paths return HTTP 401, while authenticated requests return HTTP 403.

Automated controller, service, OpenAPI, integration and authorization tests have passed. Manual Swagger and direct HTTP verification covered active, inactive and missing medicine details, customer and administrator access and invalid bearer tokens.

The complete Maven verification reported BUILD SUCCESS using Java 17 and an isolated MySQL 8.0.46 test instance on port 3307. All 387 tests passed across 28 test classes, with zero failures, zero errors and zero skipped tests.

The development database on port 3306 was used separately for manual API verification with synthetic demo data. Isolated test environment cleanup and local demo-data cleanup remain outstanding.

### Manual search verification

All five manual search verification scenarios passed on 29 December 2026.

| Scenario | Expected result | Observed result | Status |
|---|---|---|---|
| Default listing with omitted q | HTTP 200 with active medicines | HTTP 200 with active medicines | Passed |
| Explicit empty q | HTTP 400 with INVALID_INPUT | HTTP 400 with INVALID_INPUT | Passed |
| Whitespace-only q | HTTP 400 with INVALID_INPUT | HTTP 400 with INVALID_INPUT | Passed |
| Case-insensitive medicine name search | HTTP 200 with matching active medicines | HTTP 200 with Paracetamol 500mg and totalElements 1 | Passed |
| Nonmatching medicine search | HTTP 200 with empty items and zero pagination totals | HTTP 200 with empty items, totalElements 0 and totalPages 0 | Passed |

Explicit empty and whitespace-only search values return a field validation error for q with the message `Must contain 1 to 100 characters`.

The previously outstanding blank-search verification is resolved. No backend correction was required.

### Milestone closure

On 29 December 2026, the user explicitly approved:

- Closure of Phase 3.5.3 — Medicine search and category filtering.
- Phase 3.5.4 numbering and closure — Public Medicine Detail API.

These approvals close the specified implementation milestones only. They do not authorize subsequent implementation, production deployment, Git commits, pushes or deletion of local test data.

## Roadmap and exit criteria

The table defines the evidence required to finish each phase. The tracker records which checks have passed.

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

## Remaining Catalog work

The following work requires separate approval before implementation:

- Implement administrator category listing, creation, editing and activation management.
- Implement administrator medicine listing, creation and editing.
- Integrate administrative catalog changes with the existing audit infrastructure.
- Implement inventory stock adjustments and movement history.
- Verify stock validation, concurrent adjustments and transaction rollback.
- Implement Angular 17 public catalog listing, search, filtering and medicine detail screens.
- Implement Angular administrator catalog and inventory workflows.
- Complete browser-to-server integration and end-to-end Catalog regression testing.

Phase 3 remains in progress until its applicable exit criteria have been satisfied.

## Approval and release checkpoints

Record user approval before scaffolding and review the [Angular support risk](05-frontend-guidelines.md). Keep the requested stack unless a change is explicitly approved.

For the Phase 3.2 migration checkpoint, verify a clean install and a Phase 2 upgrade in isolated MySQL before applying V2–V4 locally. Require successful local Flyway history and unchanged users. The tracker records the completed checks and recovery.

Preserve existing working code, database accounts, migration history and authorization policies. Run database-backed regression tests only against a verified isolated MySQL instance.

Before beginning another Catalog implementation milestone, review the requirements, architecture, database design, API contract, security rules and progress tracker. Obtain separate explicit approval.

Before production, resolve framework support, reviewer eligibility, retention and MFA including any schema and API changes. Exercise the unrestricted and mixed-cart paths, changed pack details, cleanup racing attachment and duplicate review in the relevant phase tests.

Successful backend verification does not constitute frontend completion, full Catalog completion or production deployment approval.
