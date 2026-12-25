# 04 · Backend guidelines

Target Java 17, Spring Boot 4.x, Maven, Spring MVC REST, Spring Security, Spring Data JPA, Hibernate and MySQL 8. Use Jakarta validation and persistence APIs. Pin compatible patch versions during approved setup. Use the Spring Boot dependency management baseline.

## Proposed base package com.medicare

| Package | Responsibility |
|---|---|
| config | Environment configuration, time source and infrastructure adapters |
| security | Filter chain, JWT validation, bearer filter and access policies |
| auth | Registration, login, current profile and logout |
| customer | Account lookup, suspension and token revocation |
| catalog | Categories, medicines, public search and admin maintenance |
| inventory | Locked stock updates, adjustments and movement history |
| cart | Cart lines, revision and quote generation |
| prescription | File validation, storage interface, review and retention |
| ordering | Placement, snapshots, transitions, history and tracking |
| reporting | Dashboard and aggregate read queries |
| audit | Restricted audit writes and correlation IDs |
| common.error | Exception translation and validation errors |

Within each feature use api for controllers and request/response DTOs, application for transactional services, domain for entities and rules, and persistence for repositories and projections. Keep tests under the same package hierarchy. Use src/main/resources/db/migration for proposed Flyway migrations.

## Implementation conventions

- Controllers accept allowlisted DTOs and delegate to a service. Return [contract](06-api-documentation.md) responses. Never serialize persistence entities or accept arbitrary entity updates.
- Ordering coordinates inventory, cart and prescription services. Keep dependencies one-way. Review requests enter through ordering so decisions and compensation commit together.
- Use BigDecimal with two decimal places and explicit bounds. Use Instant in Java. Validate normalized email, trimmed text, identifier ranges, quantities and enum values. Reject unknown write fields.
- Use service transactions, explicit fetch plans and paged projections. Disable open-session-in-view. Avoid lazy access in controllers. Translate stale versions and lock conflicts to safe retryable responses. Follow [lock ordering](02-architecture.md).
- Use separate local, test and production settings. Inject secrets at runtime. Validate schema at startup. Never rely on Hibernate automatic production schema changes. Keep applied migrations immutable.
- Log correlation ID, duration, outcome and safe identifiers. Provide restricted health checks for database and storage. Keep internal errors out of public responses.

## Verification

Run Maven verify once configured. Include domain unit tests, MVC permission and validation tests, and integration tests on isolated MySQL 8 with migrations. Exercise simultaneous last-pack purchases, duplicate placement, review races, rollback after partial writes, stale cart and price changes, storage outages and query counts. Check both a clean migration and upgrade from the previous schema.

## Build and JWT integration

Java 17 meets the [Spring Boot 4 system requirements](https://docs.spring.io/spring-boot/system-requirements.html). Use Maven 3.6.3 or later and verify the selected 4.x patch with its managed JPA, Security and MySQL driver versions. Record the actual toolchain in README during phase 1.

Use Spring Security bearer authentication and JSON errors. Verify the JWT and current account on protected calls. Test login, invalid signatures, expiry, role checks, deactivation and logout.
