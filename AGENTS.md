# MediCare contributor instructions

Read this file first for every task. Check the [tracker](docs/09-progress-tracker.md) and [phase plan](docs/08-development-phases.md) before choosing work.

## Current boundary

As of 25 December 2026, Phase 3 (Catalog) remains in progress. Phase 3.4.6.6 verified safe missing-resource responses. See the [tracker](docs/09-progress-tracker.md) for regression evidence and remaining work.

Phase 3.5.1 added public category listing. Phase 3.5.2 covers only read-only `GET /api/v1/medicines` for active medicines with shared pagination and ascending name and ID ordering. Reject `q` and `categoryId` with HTTP 400 until Phase 3.5.3 is separately approved and implemented. Keep image keys private and return a null image URL. Wait for separate explicit approval before starting any later work. Roadmap entries and reserved API routes do not authorize implementation.

Preserve existing accounts and Flyway V1. Verify a backup and test the upgrade on isolated MySQL before applying migrations locally. Use the disposable MySQL test procedure and `IsolatedMySqlInitializer` for database-backed tests. Never run them against the development database. Stop if isolation cannot be verified.

## Working agreement

1. Inspect existing files and local changes. Preserve unrelated work. Read [requirements](docs/01-project-requirements.md) and [architecture](docs/02-architecture.md).
2. Check the [schema](docs/03-database-design.md), [API contract](docs/06-api-documentation.md) and [security rules](docs/07-security-rules.md) together before changing behavior. Resolve conflicting decisions with the user. Keep all affected documents in sync.
3. Follow the [backend](docs/04-backend-guidelines.md) and [frontend](docs/05-frontend-guidelines.md) guides. Keep Java 17, Spring Boot 4.x, Maven, MySQL 8 and Angular 17. Use plain CSS3 exclusively. No Tailwind, Bootstrap, Angular Material, preprocessors or UI kits.
4. Keep business rules and authorization on the server. Never trust submitted roles, prices, owners, stock or review outcomes from customers. Preserve order history and private prescription storage. Use synthetic fixtures only.
5. Add success, failure and permission tests with each feature. Exercise MySQL transactions for stock changes. Run applicable tests and builds from the relevant project directory once available. Never run destructive migration tests against shared data.
6. Update the tracker with actual results and blockers. Report files changed, checks run, skipped checks and remaining risks. Never mark unverified work complete. Update README setup instructions when actual commands exist.
