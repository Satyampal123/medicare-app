# 02 · Architecture

Use a modular Spring Boot application behind the same origin as the Angular client. Serve the SPA at / and route /api/v1 to Spring. During development use an Angular proxy. Keep API errors separate from SPA route fallback.

| Layer | Responsibility |
|---|---|
| Angular | Routes, reactive forms, responsive views, session awareness and HTTP clients |
| Spring Security | Bearer JWT authentication, role restrictions and request filtering |
| REST controllers | Validate transport data and map DTOs |
| Application services | Ownership, business rules, transaction boundaries and audit events |
| JPA / Hibernate | Repositories, locking and MySQL 8 persistence |
| Private file adapter | Quarantine, scanning, protected reads and cleanup |

Use stateless bearer authentication with a shared signing secret and a current user lookup per protected request. Angular retains access only in memory. Do not trust browser state for authorization.

## Order lifecycle

| From | Action | To |
|---|---|---|
| New | Place with required file | PENDING_REVIEW |
| New | Place without prescription requirement | CONFIRMED |
| PENDING_REVIEW | Approve / reject | CONFIRMED / REJECTED |
| CONFIRMED | Pack | PACKED |
| PACKED | Dispatch | SHIPPED |
| SHIPPED | Deliver | DELIVERED |

REJECTED and DELIVERED are terminal. Record each initial state and transition in the same transaction as the order update. Suspension prevents customer access and leaves existing fulfillment unchanged.

## Checkout transaction

1. Authenticate and lock the customer's cart. Check for an existing order by customer and idempotency key before checking cart contents. Replay the original order for the same request fingerprint. Reject a changed payload with that key.
2. Match the submitted cart revision. Lock medicine rows in ascending ID order and validate category activity, availability, quantities, prescription flags and current prices against the reviewed quote. Coordinate category changes with a locking read of the affected categories in stable order. Reject stale information and return a refresh instruction.
3. For restricted items, lock and verify the clean file belongs to this customer and is unused. Reject an unnecessary attachment.
4. Compute totals, snapshot address and items, link the file, deduct inventory, write movements and initial status, then clear and increment the cart revision. Commit together. Any failure rolls back all changes.
5. On timeout retry the identical request with the same key. A changed quote requires fresh confirmation and a new key.

## Review and recovery

Lock the order before review or fulfillment. Recheck state under lock. Rejection restores every pack under ordered inventory locks and records compensating movements. A repeated decision fails without side effects. Approval leaves inventory unchanged.

File storage cannot participate in a MySQL rollback. Quarantine under a generated key, scan before making selectable, and remove failed or orphaned objects through reconciliation. If scanning or storage fails, block attachment and allow retry. Keep file reads behind authenticated API endpoints. See [security](07-security-rules.md).

## Concurrency and review invariants

Serialize all cart mutations on the cart row before reading its lines. Recheck the reviewed name, manufacturer and pack as well as price and prescription flag. Use a current read for replay lookup after acquiring the cart lock. Lock medicine rows before category rows for catalog edits and checkout. Serialize activation and reassignment against category deactivation by locking the target category and checking it is active. Deactivation checks committed active references under that category lock. Retry a transaction aborted by a deadlock only from the beginning.

Review locks the order, then its linked file, then affected medicines in ascending ID order if restoring stock. Require PENDING_REVIEW, the expected order version and a retained CLEAN file. Commit the reviewer, review time, decision, rejection reason when applicable, order state, history, audit and any inventory restoration together. Fulfillment cannot bypass this operation. A storage outage leaves the order pending for recovery.
