# 06 · REST API contract

Base path /api/v1. Send JSON except multipart uploads and binary downloads. Use camelCase, numeric IDs, UTC ISO 8601 timestamps and decimal strings such as "80.00" for INR. Send `Authorization: Bearer <accessToken>` for protected calls. Authentication endpoints were implemented in Phase 2. Phase 3 implements public category listing, medicine listing, search, category filtering and medicine detail. Remaining routes are planned unless explicitly marked as implemented. Braces denote path parameters.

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
| GET /categories | page, size | Active categories with id and name |
| GET /medicines | q, categoryId, page, size | Active cards matching case-insensitive name or manufacturer substring |
| GET /medicines/{id} | Positive numeric medicine ID | Active medicine details including description |

User summary includes id, name, email and role. Card includes id, categoryId, sku, name, manufacturer, pack, imageUrl (nullable), price, inStock and requiresPrescription. Use approved static image assets only.

### Public category listing

`GET /api/v1/categories`

- Accessible to anonymous users, CUSTOMER and ADMIN accounts.
- Returns active categories with id and name.
- Sorts by name and ID in ascending order.
- Default page is 0 and default size is 20.
- Supported page sizes are 1–100.
- Invalid pagination returns HTTP 400.
- Invalid or expired bearer tokens return HTTP 401.

### Public medicine listing, search and category filtering

`GET /api/v1/medicines`

Returns paginated active medicine cards.

| Query parameter | Description |
|---|---|
| q | Case-insensitive substring search against medicine name or manufacturer |
| categoryId | Filter medicines by category ID |
| page | Zero-based page number, default 0 |
| size | Page size between 1 and 100, default 20 |

Search and category filtering can be combined. Results are sorted by medicine name and ID in ascending order.

SQL wildcard characters in search input are escaped to support literal substring matching.

Inactive medicines are excluded from public results. Internal image keys, raw stock quantities and administrative fields are not exposed. The imageUrl field currently returns null.

Example requests:

```http
GET /api/v1/medicines
GET /api/v1/medicines?q=Paracetamol
GET /api/v1/medicines?categoryId=2
GET /api/v1/medicines?q=Vitamin&categoryId=2
GET /api/v1/medicines?page=0&size=20
```

Search, filtering and combined-filter behavior have been implemented and verified through automated regression and manual API testing. All five manual search scenarios passed on 29 December 2026.

- Omitted `q`: HTTP 200 with active medicines.
- Explicit empty `q`: HTTP 400 with `INVALID_INPUT`.
- Whitespace-only `q`: HTTP 400 with `INVALID_INPUT`.
- Case-insensitive medicine name search: HTTP 200 with matching active medicines.
- Nonmatching search: HTTP 200 with an empty `items` array, `totalElements: 0` and `totalPages: 0`.

Empty and whitespace-only search values return a field validation error for `q` with the message `Must contain 1 to 100 characters`.

Phase 3.5.3 closure and Phase 3.5.4 numbering and closure were approved on 29 December 2026.

### Public medicine detail API

`GET /api/v1/medicines/{id}`

Implemented and verified as part of the public catalog backend.

- Accessible to anonymous users, CUSTOMER and ADMIN accounts.
- Returns only active medicines.
- Returns medicine description in addition to the public medicine card fields.
- Does not expose internal image keys, raw stock quantities or administrative fields.
- Returns imageUrl as null until approved image assets are implemented.
- Returns prices as INR decimal strings.
- Returns inStock as true when the available stock quantity is greater than zero.
- Performs read-only database access.
- Inactive and nonexistent medicines return HTTP 404.

#### Example request

```http
GET /api/v1/medicines/1
```

#### Example successful response (HTTP 200)

Illustrative synthetic medicine data:

```json
{
  "id": 1,
  "categoryId": 1,
  "sku": "TEST-MED-001",
  "name": "Paracetamol 500mg",
  "manufacturer": "Demo Pharma",
  "pack": "10 Tablets",
  "description": "Sample medicine for API testing.",
  "imageUrl": null,
  "price": "30.00",
  "inStock": true,
  "requiresPrescription": false
}
```

#### Response codes

| Status | Meaning |
|---|---|
| 200 | Active medicine retrieved successfully |
| 400 | Invalid medicine ID reaching controller validation |
| 401 | Invalid or expired bearer token, or anonymous access to a denied route |
| 403 | Authenticated access to a denied route |
| 404 | Medicine does not exist or is inactive |

A zero medicine ID returns HTTP 400. Negative and nonnumeric ID paths are rejected by the existing deny-by-default security rules before reaching the controller.

Inactive and nonexistent medicines use the same RESOURCE_NOT_FOUND error response.

#### Example error response (HTTP 404)

```json
{
  "code": "RESOURCE_NOT_FOUND",
  "message": "Resource not found.",
  "fieldErrors": {},
  "requestId": "550e8400-e29b-41d4-a716-446655440000"
}
```

Responses include a server-generated X-Request-ID header. Error responses use the shared API error structure and include the corresponding requestId.

#### Security and authorization

| Scenario | Expected response |
|---|---|
| Anonymous request for active medicine | 200 |
| CUSTOMER request for active medicine | 200 |
| ADMIN request for active medicine | 200 |
| Request for inactive medicine with valid authentication or no token | 404 |
| Request for nonexistent medicine with valid authentication or no token | 404 |
| Request with invalid bearer token | 401 |
| Anonymous request with negative or nonnumeric ID path | 401 |
| Authenticated request with negative or nonnumeric ID path | 403 |

Query parameters cannot grant administrative privileges or bypass authorization rules.

Automated controller, service, OpenAPI and authorization tests verify successful retrieval, invalid input, inactive and missing medicines, public access, invalid bearer tokens and query parameter security.

## Customer routes

Scope every lookup to the current customer.

| Method and path | Input | Result |
|---|---|---|
| GET /cart | None | Current cart quote |
| PUT /cart/items/{medicineId} | quantity (absolute), cartVersion | Add or replace line, return quote |
| DELETE /cart/items/{medicineId} | Required cartVersion query | Remove line, return quote |
| POST /prescriptions | Multipart field file | Clean upload metadata, 201 |
| GET /prescriptions | page, size | Own metadata with selectable flag |
| GET /prescriptions/{id}/file | None | Private download, 410 if purged |
| POST /orders | Placement body and Idempotency-Key header | Order detail, 201 or 200 on replay |
| GET /orders | status, page, size | Own order summaries |
| GET /orders/{id} | None | Own detail including tracking timeline |

Cart quote contains cartVersion, lines, total, requiresPrescription, canCheckout and issues. Each line includes medicineId, name, manufacturer, pack, quantity, unitPrice, subtotal, available and requiresPrescription. Upload metadata includes id, mediaType, sizeBytes, createdAt, status, selectable and optional rejection reason. Only retained, unused CLEAN records are selectable.

Placement requires a UUID Idempotency-Key, cartVersion, reviewedLines (medicineId, name, manufacturer, pack, quantity, unitPrice and requiresPrescription per line), reviewedTotal, delivery (recipient, phone, addressLine, city, state, postalCode) and prescriptionId only when required. Match the full reviewed set against server data. Fingerprint the canonical validated request for replay comparison. Never charge a client-supplied price.

Order summary includes id, createdAt, status and total. Detail adds delivery, prescriptionId if linked, item snapshots including subtotal, version and chronological events with status, createdAt and optional reason. Do not expose internal audit data.

## Administrator routes

All paths below include /admin. Require ADMIN for every operation. Admin resources include version for changes. A PATCH supplies version and changed fields only. Never update stock through the medicine editor.

| Method and path | Input | Result |
|---|---|---|
| GET /admin/categories | active, page, size | Categories including activity |
| POST /admin/categories | name | Active category, 201 |
| PATCH /admin/categories/{id} | name, active | Updated category |
| GET /admin/medicines | q, categoryId, active, lowStock, page, size | Full records including stock and activity |
| POST /admin/medicines | sku, categoryId, name, manufacturer, pack, description, price, requiresPrescription, optional imageKey | Active medicine with zero stock, 201 |
| PATCH /admin/medicines/{id} | Creation fields except sku, plus active | Updated medicine |
| POST /admin/medicines/{id}/adjustments | delta, reason, version | Movement and updated stock/version, 201 |
| GET /admin/medicines/{id}/movements | page, size | Dated movement history with kind, delta, balance and reason |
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

Low stock means an active medicine with at most ten packs, including zero. Reports use orders created in [from, to), grouped by current state. Sum current DELIVERED totals only. This measures the selected order cohort, not cash receipts during the period.

## Failures

Return {code, message, fieldErrors, requestId}. fieldErrors maps input names to messages. Example response for 409 follows.

```json
{
  "code": "QUOTE_CHANGED",
  "message": "Refresh your cart and review the new total.",
  "fieldErrors": {},
  "requestId": "req-42"
}
```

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
