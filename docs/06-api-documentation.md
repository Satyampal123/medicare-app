# 06 · REST API contract

Proposed base path /api/v1. Send JSON except multipart uploads and binary downloads. Use camelCase, numeric IDs, UTC ISO 8601 timestamps and decimal strings such as "80.00" for INR. Send `Authorization: Bearer <accessToken>` for protected calls. Phase 2 authentication and Phase 3 Catalog and Inventory APIs are implemented. Phase 4 Shopping Cart APIs are implemented and verified in the integration worktree, pending Git publication. Prescription, order and other future routes remain planned unless explicitly marked implemented. Braces denote path parameters.

Lists return {items, page, size, totalElements, totalPages}. Default page 0, size 20, maximum 100. Use stable ID tie breaks. Catalog sorts by name, histories and queues newest first. All query fields are optional unless stated. Successful operations return 200 unless specified. Creation returns 201. Include Location when the new resource has a detail URL. Empty successes return 204.

## Authentication and public routes

Registration accepts a nonblank name up to 100 characters, normalized email up to 254 characters and a nonblank password of at least 15 characters and at most 72 UTF-8 bytes. Unknown fields including role return 400. Duplicate email returns 409. Login returns 401 for incorrect credentials or inactive accounts. Both roles use the same login endpoint. Access expires in 15 minutes. Sign in again after expiry or reload. There is no refresh endpoint.

| Method and path | Input | Result |
|---|---|---|
| GET /admin/me | ADMIN bearer token | Current admin summary. Customer receives 403. |
| POST /auth/register | name, email, password | Customer summary, 201. Separate login required. |
| POST /auth/login | email, password | 200 with accessToken, expiresAt (UTC timestamp) and user (summary) |
| GET /auth/me | Signed in | Current user summary |
| POST /auth/logout | Signed in | All account tokens revoked, 204 |
| GET /categories  | page, size | Active categories with id and name |
| GET /medicines | q, categoryId, page, size | Active cards matching both supplied filters, ordered by name then ID ascending |
| GET /medicines/{id} | Required positive int64 path ID | One active card plus description, including out-of-stock medicines |

For `GET /api/v1/medicines`, omit either filter to leave it unrestricted. The server trims surrounding whitespace from `q` and matches a case-insensitive literal substring of the medicine name or manufacturer. Percent and underscore are literal characters. Supply one positive decimal 64-bit `categoryId`. Blank search terms and blank, malformed, nonpositive or overflowing IDs return 400 with `INVALID_INPUT` and field errors. An unknown category or no matches returns 200 with an empty items array. Page totals count only matches.

Example: `GET /api/v1/medicines?q=tablet&categoryId=1&page=0&size=20`.

User summary includes id, name, email and role. Card includes id, categoryId, sku, name, manufacturer, pack, imageUrl (nullable), price, inStock and requiresPrescription. Use approved static image assets only.

`GET /api/v1/medicines/{id}` returns a single flat object with the ten card fields above and `description`. The listing omits the description. The image URL is currently null and availability is true only for positive stock. Anonymous visitors, customers and administrators see the same public fields.

Missing and inactive medicines both return 404 `RESOURCE_NOT_FOUND` with empty field errors. Zero and numeric overflow return 400 `INVALID_INPUT` with an `id` field error. Only ASCII digit paths match the public route. Other segments such as `-1` or `abc` follow default denial (401 anonymous, 403 authenticated). Invalid bearer tokens return 401.

## Customer routes

Scope every lookup to the current customer.

| Method and path | Input | Result |
|---|---|---|
| GET /cart | CUSTOMER bearer token; no body | Current cart quote, 200. Lazily provisions an empty cart when needed. |
| PUT /cart/items/{medicineId} | CUSTOMER bearer token; quantity (absolute), cartVersion | Add or replace line, return updated quote, 200. |
| DELETE /cart/items/{medicineId} | CUSTOMER bearer token; required cartVersion query parameter | Remove line, return updated quote, 200. |
| POST /prescriptions | Multipart field file | Clean upload metadata, 201 |
| GET /prescriptions | page, size | Own metadata with selectable flag |
| GET /prescriptions/{id}/file | None | Private download, 410 if purged |
| POST /orders | Placement body and Idempotency-Key header | Order detail, 201 or 200 on replay |
| GET /orders | status, page, size | Own order summaries |
| GET /orders/{id} | None | Own detail including tracking timeline |

Cart quote contains cartVersion, lines, total, requiresPrescription, canCheckout and issues. Each line includes medicineId, name, manufacturer, pack, quantity, unitPrice, subtotal, available and requiresPrescription. Upload metadata includes id, mediaType, sizeBytes, createdAt, status, selectable and optional rejection reason. Only retained, unused CLEAN records are selectable.

Placement requires a UUID Idempotency-Key, cartVersion, reviewedLines (medicineId, name, manufacturer, pack, quantity, unitPrice and requiresPrescription per line), reviewedTotal, delivery (recipient, phone, addressLine, city, state, postalCode) and prescriptionId only when required. Match the full reviewed set against server data. Fingerprint the canonical validated request for replay comparison. Never charge a client-supplied price.

Order summary includes id, createdAt, status and total. Detail adds delivery, prescriptionId if linked, item snapshots including subtotal, version and chronological events with status, createdAt and optional reason. Do not expose internal audit data.

### Phase 4 - Shopping Cart APIs

All three Cart endpoints require an authenticated, active CUSTOMER.
Administrators receive 403 FORBIDDEN. Missing or invalid authentication
returns 401 UNAUTHORIZED. Cart ownership is derived from the authenticated
account, never from a client-supplied customer ID.

#### GET /api/v1/cart

Returns the current cart quote with HTTP 200. If no cart exists, the
server lazily provisions an empty cart with version zero.

#### PUT /api/v1/cart/items/{medicineId}

Adds a medicine or replaces the quantity of an existing line.

- medicineId must be a positive signed int64.
- quantity is an absolute integer between 1 and 99.
- cartVersion is the current nonnegative cart version.
- Prices, ownership and availability are determined by the server.
- A successful line mutation advances the cart version.
- Setting the existing quantity preserves the version.

Example request:

```json
{
  "quantity": 5,
  "cartVersion": 1
}
```

Example HTTP 200 response:

```json
{
  "cartVersion": 2,
  "lines": [
    {
      "medicineId": 1,
      "name": "Test Paracetamol 500mg",
      "manufacturer": "Test Manufacturer",
      "pack": "10 Tablets",
      "quantity": 5,
      "unitPrice": "50.00",
      "subtotal": "250.00",
      "available": true,
      "requiresPrescription": false
    }
  ],
  "total": "250.00",
  "requiresPrescription": false,
  "canCheckout": true,
  "issues": []
}
```

#### DELETE /api/v1/cart/items/{medicineId}

Removes the specified medicine from the customer's cart.

Example:

`DELETE /api/v1/cart/items/1?cartVersion=2`

The cartVersion query parameter is required and must be nonnegative.
Removing an existing line advances the cart version. Removing an
absent line with a current version is a no-op.

Example HTTP 200 response after removing the final line:

```json
{
  "cartVersion": 3,
  "lines": [],
  "total": "0.00",
  "requiresPrescription": false,
  "canCheckout": false,
  "issues": []
}
```

#### Cart quote and concurrency rules

- Calculate unit prices, subtotals and totals on the server.
- Represent monetary values as decimal strings with two fractional digits.
- Recalculate availability from current catalog and inventory data.
- An unavailable line produces an UNAVAILABLE issue with its medicineId.
- An empty cart or a cart containing unavailable lines cannot proceed to checkout.
- Inventory changes can alter availability without changing cartVersion.
- Cart operations do not reserve or deduct stock.
- Reject stale cart versions with HTTP 409 VERSION_CONFLICT.
- Refresh the cart after a version conflict before submitting another mutation.
- Invalid inputs return HTTP 400 INVALID_INPUT.
- Cart version and medicine version are independent concurrency tokens.

Cart checkout eligibility does not guarantee successful future order
placement. Prescription, delivery, payment and final stock validation
belong to later workflows.

#### Phase 4 integration verification

- Integrated backend regression: 915/915 tests passed, with zero failures, errors or skipped tests.
- Integrated executable JAR packaging completed successfully.
- OpenAPI exposes 16 paths and 19 operations, including all three Cart APIs.
- Swagger verification covered cart quantity updates, version advancement, inventory-dependent availability and line removal.
- Reducing medicine stock from 10 to 3 packs made a cart containing 5 packs unavailable for checkout without changing its cart version.
- Removing the final line returned an empty cart at version 3.
- Customer access to an administrator endpoint and unauthenticated cart access were denied.

#### Known limitations

- Swagger documents some administrator numeric request fields as strings, although the implemented JSON contract requires integers. Use numeric categoryId, version and delta values.
- Manual Swagger verification was focused and did not independently exercise every error and concurrency scenario.
- Angular frontend, end-to-end integration and production readiness remain pending.
- Phase 4 backend is locally verified and committed at b182d53. Publication remains pending.



## Administrator routes

All paths below include /admin. Require ADMIN for every operation. Admin resources include version for changes. A PATCH supplies version and changed fields only. Never update stock through the medicine editor.

| Method and path | Input | Result |
|---|---|---|
| GET /admin/categories | active, page, size | Verified in 3.6.1. Each item contains only id, name, active and version. |
| POST /admin/categories | name | Verified in 3.6.2. Returns 201 with id, name, active and version. |
| PATCH /admin/categories/{id} | version and at least one of name or active | Verified in 3.6.3. Returns 200 with id, name, active and version. |
| GET /admin/medicines | q, categoryId, active, lowStock, page, size | Verified in 3.7.1. Read-only administrative page including stock and activity. |
| POST /admin/medicines | categoryId, sku, name, manufacturer, pack, description, price, requiresPrescription | Active medicine with zero stock, 201 |
| PATCH /admin/medicines/{id} | version and at least one editable field below | Locally verified in 3.7.3. Editing, activation and deactivation return 200 with the administrative medicine. |
| POST /admin/medicines/{id}/adjustments | delta, reason, version | 201 with one movement and updated stock and version |
| GET /admin/medicines/{id}/movements | page, size | ADMIN history, newest first by createdAt then ID |
| GET /admin/customers | q, active, page, size | Customer summaries with active and version |
| GET /admin/customers/{id} | None | Customer summary with active, version and createdAt |
| PATCH /admin/customers/{id} | active | Updated customer |
| GET /admin/orders | customerId, status, page, size | Order summaries with customerId |
| GET /admin/orders/{id} | None | Order detail with customerId |
| PATCH /admin/orders/{id}/status | version, status | Updated detail for legal fulfillment step |
| GET /admin/prescriptions | page, size | Pending review queue with orderId, orderVersion and file metadata |
| GET /admin/prescriptions/{id}/file | Pending review only | Audited private download |
| POST /admin/prescriptions/{id}/review | orderVersion, decision APPROVED or REJECTED, reason required for rejection | Updated order detail |
| GET /admin/dashboard | None | pendingReview, confirmed, packed, shipped and lowStock counts |
| GET /admin/reports/orders | Required from and to UTC timestamps | countsByStatus, deliveredValue, currency |

**POST /api/v1/admin/medicines** requires an ADMIN bearer token and `Content-Type: application/json`. Send one object with exactly eight required fields. Omitted, null, duplicate, unknown or mistyped fields, malformed JSON and trailing content return 400. No scalar coercion is allowed.

```json
{
  "categoryId": 1,
  "sku": "MED-PARA-500-10",
  "name": "Paracetamol 500 mg",
  "manufacturer": "Example Pharma",
  "pack": "Strip of 10 tablets",
  "description": "Synthetic catalog description.",
  "price": "25.50",
  "requiresPrescription": false
}
```

- `categoryId` is a JSON integer from 1 through 9223372036854775807. The transaction locks the category for writing and verifies activity under that lock.
- Supply nonblank strings for `sku`, `name`, `manufacturer`, `pack` and `description`. Java `strip()` removes surrounding whitespace and preserves internal formatting and case. The first four limits are 64, 160, 160 and 100 Unicode code points respectively. Description allows up to 65,535 UTF-8 bytes after stripping. Malformed Unicode is invalid.
- SKU is immutable and globally unique across categories and activity states. MySQL enforces case-insensitive, accent-sensitive uniqueness.
- `price` is an INR string per pack from `"0.01"` through `"9999999999.99"` matching `^(0|[1-9][0-9]{0,9})(\.[0-9]{1,2})?$`. No whitespace, signs, exponents or rounding. The response always shows two fractional digits.
- `requiresPrescription` is a JSON boolean. Omit all server-managed fields including stock, active, version, imageKey and imageUrl. Uploads and initial inventory adjustments are separate workflows.

HTTP 201 returns one 14-field admin medicine object as defined for the listing below, with the generated ID, locked category name, active true, stock 0, version 0 and imageUrl null. Headers include `Location: /api/v1/medicines/{id}` and the server-generated `X-Request-ID`. The medicine and one MEDICINE_CREATED audit event commit together. No inventory movement is created. Public detail reports inStock false.

Errors use the shared problem body. Invalid input returns 400 `INVALID_INPUT`, missing or invalid authentication 401 `UNAUTHORIZED`, CUSTOMER 403 `FORBIDDEN`, missing category 404 `RESOURCE_NOT_FOUND`, inactive category or duplicate SKU 409 `RESOURCE_CONFLICT`, unsupported content type 415 `UNSUPPORTED_MEDIA` and unexpected persistence or audit failures 500 `SERVER_ERROR`.

**POST /api/v1/admin/medicines/{id}/adjustments** requires ADMIN, a positive signed int64 medicine ID and one application/json object with exactly three fields.

```json
{"version":0,"delta":100,"reason":"Initial inventory received"}
```

- `version` is the current medicine version, a JSON integer from 0 through 9223372036854775807.
- `delta` is a nonzero signed int32 JSON integer in whole packs. Positive adds, negative removes. The cart limit does not apply.
- `reason` is a UTF-8 encodable string of 1–300 Unicode code points after Java `strip()`. Preserve case, punctuation and internal spacing. Reject malformed Unicode.
- Reject missing, duplicate, unknown or null properties, trailing content, coercion, fractions and exponents. Never submit an actor, medicine ID, kind, balance or stock in the body.

Use an adjustment for initial inventory and a new compensating adjustment for corrections. Both directions are allowed for active and inactive medicines, including those in inactive categories. Stock stays within 0–2147483647. Activity never changes automatically. Active medicines remain visible at zero with inStock false. Low stock means active with at most ten packs.

HTTP 201 returns a snapshot with a generated movement ID, persisted UTC timestamp, trusted actor ID, resulting balance equal to stock, and the medicine version incremented once. The response includes X-Request-ID and no Location. Example values follow.

```json
{
  "movement": {
    "id": 101, "medicineId": 42, "kind": "ADJUSTMENT", "delta": 100,
    "balance": 100, "reason": "Initial inventory received", "actorId": 7,
    "createdAt": "2026-12-29T14:30:00.123456Z"
  },
  "stock": 100,
  "version": 1
}
```

Use the shared problem envelope. Authentication and ADMIN authorization (401 UNAUTHORIZED, 403 FORBIDDEN) precede validation (415 UNSUPPORTED_MEDIA, 400 INVALID_INPUT). A missing medicine returns 404 RESOURCE_NOT_FOUND. A stale version returns 409 VERSION_CONFLICT before stock checks. Insufficient stock, overflow or exhausted version returns 409 RESOURCE_CONFLICT. Unexpected write or audit failure rolls back with 500 SERVER_ERROR.

Replaying a committed request with its old version conflicts. There is no durable idempotency key. After an ambiguous network failure, verify the medicine ID, SKU, stock, version and available ledger or audit evidence before deciding whether another adjustment is necessary. Never automatically retry or substitute a newer version.

### Administrator inventory history

**GET /api/v1/admin/medicines/{id}/movements** requires ADMIN bearer authentication. The request has no body. For example, use `GET /api/v1/admin/medicines/4/movements?page=0&size=3`. The path accepts ASCII digits representing a positive signed int64. Zero and overflow return 400. Nonmatching path segments follow default denial.

Optional `page` (default 0) and `size` (default 20, range 1–100) each accept one ASCII digit string within signed int32. Leading zeros are valid. Reject repeated keys even with identical values, empty values, signs, whitespace, decimal points, overflow and offsets above 2147483647. Ignore unknown keys including sort. After authorization, validate ID and pagination before checking existence. Errors use the shared envelope with 400 INVALID_INPUT, 401 UNAUTHORIZED, 403 FORBIDDEN, 404 RESOURCE_NOT_FOUND for a missing medicine and 500 SERVER_ERROR.

HTTP 200 returns `{items, page, size, totalElements, totalPages}`. Page, size and totalPages are int32. Total elements is int64. Empty histories have empty items and zero totals. Pages beyond the end retain the requested page, size and matching totals. Each item contains exactly id, medicineId and actorId (int64), kind and reason (strings), delta and balance (signed int32 packs and nonnegative resulting packs respectively) and createdAt (persisted UTC ISO 8601 timestamp with up to microsecond precision). V4 supports ADJUSTMENT. Return stored balances even for opening stock predating the ledger.

Include inactive medicines and categories. Order by createdAt descending then ID descending. Each read uses one snapshot. New inserts between requests can shift offset pages and repeat records. Refresh from page zero to see the latest entries. No movement, stock, version or audit changes occur.

**PATCH /api/v1/admin/medicines/{id}** requires ADMIN, a positive signed int64 path ID and one application/json object. Send the current `version` as a JSON integer from 0 through 9223372036854775807 and at least one of `categoryId`, `name`, `manufacturer`, `pack`, `description`, `price`, `requiresPrescription` and `active`. Supplied fields follow the POST limits and types above. Activity is a JSON boolean. Reject nulls, duplicate keys, trailing content, coercion and all other properties, including SKU, stock, images, timestamps and actor or audit data.

```json
{"version":0,"name":"Updated pack","price":"40.50","active":false}
```

Omitted fields retain their exact stored values. The private image key and stock never change. No movement is created. Activation allows zero stock and deactivation allows positive stock. Every new target must be active. An inactive medicine can remain under its existing inactive category. Repair an active medicine under an inactive category by deactivating it or moving it to an active category. Public visibility follows medicine activity.

HTTP 200 returns the same 14 fields as an admin listing item with null imageUrl and a server-generated X-Request-ID. The response is a transaction snapshot. A later transaction can change it. One real edit increments version once. A current no-op after text stripping and numeric price comparison preserves version and timestamps without an UPDATE or audit.

Authenticate and authorize first (401/403), validate input (400, unsupported media 415), find the medicine (404), compare version (409 `VERSION_CONFLICT`, including stale no-ops), then check category existence (404 `RESOURCE_NOT_FOUND`) and eligibility (409 `RESOURCE_CONFLICT`). Unexpected persistence or audit failures roll back with 500 `SERVER_ERROR`. The shared error envelope and request header apply.

**GET /api/v1/admin/medicines** requires ADMIN. It returns both medicine activity states, including medicines in inactive categories. It performs no writes and emits no audit events. Combine supplied filters with AND. Unknown parameters are ignored.

- `q` matches a case-insensitive literal substring of name or manufacturer. Strip surrounding whitespace and reject a blank result. Internal whitespace, percent and underscore are literal.
- `categoryId` accepts ASCII digits representing a positive signed 64-bit integer. Unknown IDs yield an empty page.
- `active` and `lowStock` accept only lowercase `true` or `false`. Omission leaves that filter unrestricted. Low stock means active with 0–10 packs inclusive. False selects inactive medicines or stock above ten. Inactive plus low stock returns an empty page.
- `page` defaults to 0 and `size` to 20. Both require ASCII digits within signed 32-bit range. Size must be 1–100 and the offset must fit a signed 32-bit integer.

HTTP 200 returns the standard page ordered by name then ID ascending. Pages beyond the end retain matching totals. Each item contains only `id`, `categoryId`, `categoryName`, `sku`, `name`, `manufacturer`, `pack`, `description`, `imageUrl` (null, storage key private), `price` (two-decimal INR string), `stock` (packs), `requiresPrescription`, `active` and `version`.

Errors use the shared response with trusted request ID. Invalid input returns 400 `INVALID_INPUT` with field errors, missing or invalid authentication 401 `UNAUTHORIZED`, insufficient role 403 `FORBIDDEN` and unexpected failures 500 `SERVER_ERROR`.

For `GET /api/v1/admin/categories`, omit `active` for both states or send lowercase `true` or `false`. Sort by name then ID ascending. The standard page defaults and limits apply. Blank or invalid filters and invalid pagination return 400 `INVALID_INPUT` with a field error. Missing or invalid authentication returns 401. Authenticated customers receive 403. Listing writes no audit event.

For `POST /api/v1/admin/categories`, send only a JSON string field named `name`, for example `{"name":"Pain Relief"}`. The server strips surrounding whitespace and preserves case, punctuation and internal spaces. The result must be nonblank and at most 100 Unicode code points. Invalid names return 400 with a name field error. Malformed JSON and extra fields also return 400. Unsupported media types return 415. Names are unique across active and inactive categories. Case-insensitive duplicates after trimming return 409 `RESOURCE_CONFLICT`.

Creation requires ADMIN and returns the generated ID, normalized name, `active: true` and initial `version: 0`. There is no Location header because no category detail URL exists. Exactly one CATEGORY_CREATED success event commits with the category, linked by the server-generated X-Request-ID.

### Edit a category

Send `PATCH /api/v1/admin/categories/{id}` with an ADMIN bearer token and `Content-Type: application/json`. Use a positive decimal int64 ID and the current version from the administrative listing. Zero and numeric overflow return 400. Nondigit segments and a separate status path follow default denial. A missing category returns 404.

Example request for category 1

```json
{"version":0,"name":"  Edited Care  ","active":false}
```

HTTP 200 response

```json
{"id":1,"name":"Edited Care","active":false,"version":1}
```

Supply a nonnegative int64 JSON integer for version and at least one editable field. Name follows the creation rules. Active accepts only a JSON boolean. Omit unchanged fields. Explicit nulls, unknown properties, coerced strings, fractional versions and malformed bodies return 400. Unsupported media types return 415. Missing or invalid authentication returns 401 and customers receive 403.

A stale version returns 409 `VERSION_CONFLICT` even if the values match. Optimistic locking also rejects competing writes. A current no-op returns the state read with unchanged version and timestamp and no audit. It issues no versioned UPDATE, so an ordinary no-op cannot detect a later concurrent write. A case-only self-rename counts as a change. Duplicate names including inactive categories and deactivation with any active medicine (even zero stock) return 409 `RESOURCE_CONFLICT`. No medicine or stock change cascades.

One successful edit increments version once. Each actual change generates CATEGORY_RENAMED, CATEGORY_ACTIVATED or CATEGORY_DEACTIVATED as applicable. A combined edit records rename first and both events share X-Request-ID. An audit failure rolls back the entire edit and any earlier event.

Low stock means an active medicine with at most ten packs, including zero. Reports use orders created in [from, to), grouped by current state. Sum current DELIVERED totals only. This measures the selected order cohort, not cash receipts during the period.

## Failures

Return {code, message, fieldErrors, requestId}. fieldErrors maps input names to messages. Example response for 409 follows.

    {"code":"QUOTE_CHANGED","message":"Refresh your cart and review the new total.","fieldErrors":{},"requestId":"req-42"}

| Status | Meaning |
|---|---|
| 400 | Invalid fields, malformed key or missing required file reference |
| 401 / 403 | Missing, expired or invalid token or invalid login / denied role |
| 404 / 410 | Missing or unowned resource / authorized file already purged |
| 409 | Duplicate, stale version, changed quote, stock shortage, reused key with different input or forbidden transition |
| 413 / 415 / 422 | Oversize, unsupported type or unsafe file |
| 429 | Rate limited. Include Retry-After. |
| 500 / 503 | Unexpected failure / temporary dependency outage |

## Write and retry details

- PATCH requires version and at least one editable field. For fulfillment the only targets are PACKED, SHIPPED and DELIVERED in [lifecycle order](02-architecture.md). A stale version or repeated decision returns 409. Review requires orderVersion and rejects a reason on approval.
- A cart line appears exactly once in reviewedLines. Sort by medicineId and normalize money to two decimal places before hashing the full request. Same customer, key and fingerprint return the existing order with its current state. Changed input with a used key returns 409. Reload and reconfirm after QUOTE_CHANGED.
- canCheckout means a nonempty cart with valid, available lines. Delivery and file validation still apply at placement. issues contains code and medicineId for unavailable lines. selectable excludes linked or purged files. Review queue metadata includes the prescription id.
- Validate delivery fields against [column limits](03-database-design.md). Require nonblank strings, preserve leading zeros in phone and postalCode and reject control characters. Reject oversized totals with 422. Return 503 for scanner or storage outages.
