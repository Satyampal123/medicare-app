# MediCare contributor instructions

Read this file first for every task. Check the [tracker](docs/09-progress-tracker.md) and [phase plan](docs/08-development-phases.md) before choosing work.

## Current boundary

As of 29 December 2026, Phase 3 (Catalog) remains in progress. Phase 3.4.6.6 verified safe missing-resource responses. See the [tracker](docs/09-progress-tracker.md) for regression evidence and remaining work.

Phase 3.5.1 added public category listing. Phase 3.5.2 added read-only `GET /api/v1/medicines` for active medicines with shared pagination and ascending name and ID ordering.

Phase 3.5.3 implemented case-insensitive medicine name and manufacturer substring search, category filtering, combined filters, stable pagination and SQL wildcard escaping. Automated regression and all five manual search verification scenarios passed. Explicit empty and whitespace-only search values return HTTP 400, omitted search returns active medicines, and nonmatching search returns an empty paginated response with HTTP 200. Phase 3.5.3 closure was approved on 29 December 2026.

Phase 3.5.4 implements the public Medicine Detail API, read-only `GET /api/v1/medicines/{id}` for active medicines, including description. Inactive and nonexistent medicines return the same safe HTTP 404 response. Invalid IDs reaching controller validation return HTTP 400. Preserve existing deny-by-default authorization rules and invalid bearer token handling. Phase 3.5.4 numbering and milestone closure were approved on 29 December 2026.

Public catalog APIs support anonymous, CUSTOMER and ADMIN access under existing security policies. Keep internal image keys private and return a null image URL. Do not expose raw stock quantities or administrative fields in public medicine responses.

The latest full Maven regression passed 387/387 tests across 28 test classes, with zero failures, errors or skipped tests, using Java 17 and isolated MySQL 8.0.46 on port 3307. Manual verification covered public medicine listing, medicine detail, search, category filtering and role-based access. All five manual search scenarios passed, including explicit empty search, whitespace-only search, case-insensitive search and nonmatching search. See the tracker for evidence, limitations and remaining work.

Phases 3.5.3 and 3.5.4 are verified and formally closed. Phase 3 (Catalog) remains in progress. Administrative category and medicine management, inventory adjustments, movement history, Angular catalog screens and end-to-end integration remain pending.

Wait for separate explicit approval before starting any later work. Roadmap entries and reserved API routes do not authorize implementation. Successful backend verification does not authorize production deployment or establish completion of the entire Catalog phase.

Preserve existing accounts and Flyway V1. Verify a backup and test the upgrade on isolated MySQL before applying migrations locally. Use the disposable MySQL test procedure and `IsolatedMySqlInitializer` for database-backed tests. Never run them against the development database. Stop if isolation cannot be verified.

Preserve existing migration history and unrelated local changes. Never commit database credentials, JWT secrets or local diagnostic files containing sensitive information. Do not delete the isolated test directory or local synthetic records without separate approval. Obtain explicit approval before committing or pushing changes.

## Working agreement

1. Inspect existing files and local changes. Preserve unrelated work. Read [requirements](docs/01-project-requirements.md) and [architecture](docs/02-architecture.md).
2. Check the [schema](docs/03-database-design.md), [API contract](docs/06-api-documentation.md) and [security rules](docs/07-security-rules.md) together before changing behavior. Resolve conflicting decisions with the user. Keep all affected documents in sync.
3. Follow the [backend](docs/04-backend-guidelines.md) and [frontend](docs/05-frontend-guidelines.md) guides. Keep Java 17, Spring Boot 4.x, Maven, MySQL 8 and Angular 17. Use plain CSS3 exclusively. No Tailwind, Bootstrap, Angular Material, preprocessors or UI kits.
4. Keep business rules and authorization on the server. Never trust submitted roles, prices, owners, stock or review outcomes from customers. Preserve order history and private prescription storage. Use synthetic fixtures only.
5. Add success, failure and permission tests with each feature. Exercise MySQL transactions for stock changes. Run applicable tests and builds from the relevant project directory once available. Never run destructive migration tests against shared data.
6. Update the tracker with actual results and blockers. Report files changed, checks run, skipped checks and remaining risks. Never mark unverified work complete. Update README setup instructions when actual commands exist.
