# 03 · MySQL 8 database design

Use InnoDB, utf8mb4, UTC DATETIME(6) timestamps and versioned migrations. Each table has a generated BIGINT primary key id and created_at timestamp. All columns are required unless marked ?. Foreign keys below reference id and use BIGINT. Use INT for counts, BOOLEAN for flags, DECIMAL(12,2) for INR and VARCHAR(32) for constrained status values. Use BIGINT version for optimistic concurrency on mutable records. Store updated_at on mutable records.

## Tables

The table list describes the target schema. Phase 3.2 adds categories and audit_events in V2, medicines in V3 and inventory_movements in V4. V4 accepts only ADJUSTMENT. Add order_id, order references, order movement uniqueness and SALE/RESTORE checks with the future order migration. See the [tracker](09-progress-tracker.md) for local deployment status.

| Table | Fields beyond common columns | Constraints and relationships |
|---|---|---|
| users | name VARCHAR(100), email VARCHAR(254), password_hash VARCHAR(255), role, active, version | Unique normalized email. CUSTOMER or ADMIN. |
| categories | name VARCHAR(100), active, version | Unique case-insensitive name |
| medicines | category_id → categories, sku VARCHAR(64), name VARCHAR(160), manufacturer VARCHAR(160), pack VARCHAR(100), description TEXT, image_key VARCHAR(255)?, price, stock, requires_prescription, active, version | Unique SKU, price positive, stock nonnegative |
| carts | customer_id → users, version | Unique customer. Provision during the future cart phase, including existing customers. |
| cart_items | cart_id → carts, medicine_id → medicines, quantity | Unique (cart_id, medicine_id), quantity 1–99 |
| prescriptions | customer_id → users, storage_key VARCHAR(255), media_type VARCHAR(64), size_bytes INT, status, reviewer_id? → users, reviewed_at?, reason VARCHAR(300)?, purge_started_at?, purged_at?, version | Unique storage key. CLEAN, APPROVED or REJECTED. Only successful scans enter this table. |
| orders | customer_id → users, prescription_id? → prescriptions, request_key CHAR(36), request_hash CHAR(64), status, total, recipient VARCHAR(100), phone VARCHAR(20), address_line VARCHAR(255), city VARCHAR(100), state VARCHAR(100), postal_code VARCHAR(12), version | Unique prescription_id and unique (customer_id, request_key). Positive total. States in [architecture](02-architecture.md). |
| order_items | order_id → orders, medicine_id → medicines, sku VARCHAR(64), name VARCHAR(160), manufacturer VARCHAR(160), pack VARCHAR(100), unit_price, quantity, requires_prescription | Unique (order_id, medicine_id), positive price, quantity 1–99. Immutable snapshots. |
| order_events | order_id → orders, actor_id → users, status, reason VARCHAR(300)? | Append only. Unique (order_id, status) for the one-way lifecycle. |
| inventory_movements | medicine_id → medicines, actor_id → users, order_id? → orders, kind VARCHAR(32), delta INT, balance INT, reason VARCHAR(300) | ADJUSTMENT, SALE or RESTORE. Nonzero delta, nonnegative balance. Unique (order_id, medicine_id, kind) for order movements. |
| audit_events | actor_id? → users, action VARCHAR(80), target_type VARCHAR(40), target_id BIGINT?, outcome VARCHAR(32), correlation_id VARCHAR(64) | Append only. Logical target may refer to different tables. No payloads. |

## Relationship and integrity rules

- One category has many medicines. Block category deactivation while any active medicine refers to it. A medicine starts with zero stock. Record initial stock as an adjustment.
- Once carts are implemented, a customer owns one cart and many orders and uploads. A cart or order has many lines, each for one medicine. An order must contain at least one line. Increment cart version on every line change.
- A prescription links to zero or one order. Enforce matching owner with a unique (customer_id, id) on prescriptions and composite FK (customer_id, prescription_id) on orders. A linked CLEAN file awaits review. Require reviewer and timestamp for either decision and reason for rejection. Retain metadata after authorized file deletion.
- A user can act on many events. Enforce role-specific references in services. Restrict parent deletion. Deactivate users and catalog entries. Only cart lines may cascade on cart deletion.
- Use database checks for ranges and allowed values on a MySQL 8 release enforcing CHECK constraints. Validate cross-row totals and stock ledger consistency in services and reconciliation tests. Payment method and currency are fixed for this release.

## Query indexes

Add medicines(category_id, active, name, id), medicines(active, stock), users(role, active, name), orders(customer_id, created_at, id), orders(status, created_at), orders(created_at), prescriptions(customer_id, created_at), order_events(order_id, created_at, id), inventory_movements(medicine_id, created_at) and audit_events(actor_id, created_at). Index all remaining FK paths. Profile substring searches with realistic volumes before introducing a search service.

## Implementation constraints

- Require a maintained MySQL 8 release with enforced [CHECK constraints](https://dev.mysql.com/doc/refman/8.0/en/create-table-check-constraints.html). Enforcement starts at 8.0.16. Use VARCHAR(32) for role and outcome, DATETIME(6) for all timestamp fields and DECIMAL(12,2) for price, unit_price and total. Reject totals outside this range before committing.
- Mutable rows are users, categories, medicines, carts, cart_items, prescriptions and orders. Use the cart version as the external concurrency token for all line edits. A cart can have zero lines. Administrators have no shopping cart.
- Require size_bytes between 1 and 5242880. CLEAN has no reviewer, decision time or reason. APPROVED requires reviewer and time with no reason. REJECTED also requires a nonblank reason. A file with purge_started_at set cannot be attached or read. Require purge_started_at before purged_at. Keep the composite ownership FK and the unique nullable prescription reference.
- ADJUSTMENT requires a null order_id. SALE and RESTORE require an order and respectively negative and positive deltas. Enforce a composite FK from movements (order_id, medicine_id) to the unique order_items pair. Insert the line before its movement. Reconcile each balance with prior balance plus delta, starting at zero.
