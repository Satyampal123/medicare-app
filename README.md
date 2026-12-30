# MediCare

MediCare is a planned online pharmacy storefront with a customer shopping journey and an administrator workspace for catalog, inventory, prescriptions and fulfillment. Tata 1mg informs the shopping experience. MediCare will use original branding, assets and layouts.

**Status** — All 11/11 Phase 3 (Catalog) APIs are implemented locally. Formal phase closure is pending. PR #4 merged medicine creation and editing into main at `1ecaf00`. Phase 3.8.1 stock adjustments were accepted and published on the feature branch at `99ca964`. The user accepted Phase 3.8.2 administrator movement history on 30 December 2026. Commit and publication are pending. Phase 3.8.3 requires separate approval. See the [tracker](docs/09-progress-tracker.md) for evidence limits and the unresolved historical discrepancy.

**API coverage** — The local Phase 3.8.2 working tree covers 16/36 documented operations (44.4%) and 16/41 provisionally (39.0%). Published `feature-SatyamPal` at `99ca964` covers 15/36 (41.7%) and 15/41 (36.6%). Published main (`origin/main` at `1ecaf00`) covers 14/36 (38.9%) and 14/41 (34.1%). Local `main` remains at `a123e70` with 12 operations. The contract lists 36 distinct method and path pairs. Five additional contracts could not be established, so 41 remains provisional. These figures describe API coverage only.

| Location | Intended contents |
|---|---|
| frontend/ | Angular 17, TypeScript, HTML5 and plain CSS3 |
| backend/ | Java 17, Spring Boot 4.x, Spring Security, Spring Data JPA, Hibernate, Maven and REST |
| docs/ | Product, engineering and verification plans |

MySQL 8 will store relational data. Prescription files will use separate private storage.

## Reading guide

Start with [AGENTS.md](AGENTS.md) for coding instructions.

| Document | Use it to find |
|---|---|
| [01 Requirements](docs/01-project-requirements.md) | Actors, shopping rules and acceptance examples |
| [02 Architecture](docs/02-architecture.md) | Boundaries, transactions and failure recovery |
| [03 Database](docs/03-database-design.md) | Tables, keys, indexes and invariants |
| [04 Backend](docs/04-backend-guidelines.md) | Packages, responsibilities and tests |
| [05 Frontend](docs/05-frontend-guidelines.md) | Routes, components and visual standards |
| [06 REST API](docs/06-api-documentation.md) | Requests, responses and permissions |
| [07 Security](docs/07-security-rules.md) | Access, privacy and upload controls |
| [08 Phases](docs/08-development-phases.md) | Delivery sequence and exit criteria |
| [09 Tracker](docs/09-progress-tracker.md) | Current state and pending decisions |

## Local builds

From backend/ run `mvn compile` with JAVA_HOME pointing to JDK 17 and Maven on PATH. Check `mvn -v` first. The build used JDK 17.0.12, Maven 3.9.16 and Spring Boot 4.2.0. Compilation requires no database.

## Authentication setup

The backend checks required settings before Flyway runs. Local .env files are ignored by Git and are not loaded automatically. In Windows PowerShell, start from the repository root with an existing MySQL development schema. Stop any previous backend using port 8080 before launching another instance.

```powershell
Set-Location backend
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
$env:DB_URL = 'jdbc:mysql://localhost:3306/medicare'
$db = Get-Credential -Message 'Local MySQL application account'
$env:DB_USERNAME = $db.UserName
$env:DB_PASSWORD = $db.GetNetworkCredential().Password
$key = Read-Host 'Base64 JWT signing key' -AsSecureString
$env:JWT_SECRET = [Net.NetworkCredential]::new('', $key).Password
& "$env:JAVA_HOME\bin\java.exe" -jar target/medicare-0.0.1-SNAPSHOT.jar
```

The JAR command requires a successful Maven package or verify build. Run in the same terminal as the environment setup. In Postman use No Auth for login and omit any manual Authorization header. A database password is separate from the registered MediCare password.

In an isolated MySQL 8 database, grant the application access to its schema and allow Flyway to create the users table and schema history. Set DB_USERNAME, DB_PASSWORD and optionally DB_URL (default jdbc:mysql://localhost:3306/medicare). Supply JWT_SECRET as standard Base64 of at least 32 cryptographically random bytes from a secret manager. Never commit secrets. From backend/ run `mvn spring-boot:run`. Flyway runs before Hibernate validation.

For `mvn verify`, separately supply TEST_DB_URL, TEST_DB_USERNAME, TEST_DB_PASSWORD and TEST_JWT_SECRET using a disposable empty MySQL 8 schema and an independent key. Tests migrate that schema and leave synthetic accounts there. Never target shared data. In frontend/ run `npm test -- --watch=false --browsers=ChromeHeadless` with Chrome installed.

From frontend/ use Node 18.20.8 and npm 10.8.2. Run `npm ci` followed by `npm run build -- --configuration production`. Run `npm start` for the local shell at http://localhost:4200 with /api/** proxied to http://localhost:8080. Visit /register, /login or /admin/login. Use HTTPS outside isolated loopback development. See [security rules](docs/07-security-rules.md) for administrator provisioning.

Angular 17 is outside support. See the [compatibility notes](docs/05-frontend-guidelines.md). Complete the security guide's release checks before live use.
