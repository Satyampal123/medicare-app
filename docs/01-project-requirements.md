# 01 · Project requirements

Deliver a responsive medicine store in which customers can identify the correct pack, understand availability and prescription requirements before checkout, and follow fulfillment. Administrators manage the catalog and review orders.

## Actors and acceptance criteria

| ID | Actor and capability | Observable result |
|---|---|---|
| C1 | Visitor registers and signs in | A unique email creates a customer account. Invalid credentials fail generically. Logout ends access. |
| C2 | Visitor browses, searches and filters | Name or manufacturer search combines with one category. Pagination preserves criteria. Empty results allow clearing filters. |
| C3 | Visitor opens a medicine | Detail shows pack, manufacturer, description, price, stock availability and prescription flag. Inactive items are hidden. |
| C4 | Customer manages cart | Sign-in is required to add. Changing or removing a line updates totals. The cart survives logout. Unavailable lines block checkout. |
| C5 | Customer uploads a prescription | Only supported files pass validation. The customer sees upload status and can select an unused file at checkout. |
| C6 | Customer checks out | Review delivery details, packs, quantities and total. Missing required documentation prevents submission. Success returns one order reference. |
| C7 | Customer views history and tracking | Newest orders appear first. Detail preserves purchased prices, delivery snapshot and dated status updates including rejection reason when applicable. |
| A1 | Admin signs in | Only an active administrator accesses the dashboard and administration routes. |
| A2 | Admin manages categories and medicines | Create, edit and deactivate records. Duplicate category names and SKUs fail. Referenced history remains readable. |
| A3 | Admin adjusts inventory | Record a reason and signed quantity. Negative resulting stock fails. Changes are traceable. |
| A4 | Admin manages customers | Search by name or email, inspect account and orders, suspend or reactivate. Suspension ends access without deleting history. |
| A5 | Admin reviews prescriptions | Open a protected file against its order, approve or reject once, and supply a customer-safe reason for rejection. |
| A6 | Admin fulfills orders | Filter by status, inspect items and shipping details, and advance only allowed steps. |
| A7 | Admin monitors operations | Dashboard shows work queues and low stock. Date-range reports show order counts by status and delivered value. |

## Proposed first release

- Use INR, cash on delivery, one warehouse and one delivery address per order. Listed prices include applicable taxes. No extra shipping charge. Total equals the sum of pack price times quantity.
- A medicine represents one sellable pack. Limit each distinct cart line to 1–99 packs. Cart quantities reserve no stock.
- One clean, unused prescription must cover the entire order if any line requires it. Review occurs after placement. Rejection ends the order. A customer may place a new order with a new file.
- Tracking uses internal status updates. Online payments, courier integration, guest carts, customer cancellation, returns and automated clinical decisions are outside this proposal.
- Use fictional products and synthetic files during development. Real dispensing requires operational and professional review under [release controls](07-security-rules.md).

## Acceptance walkthrough

Buy two packs at ₹80 and one prescription pack at ₹120. Verify ₹280 at checkout. Submission without a file leaves stock and cart unchanged. Add a clean file and submit twice with the same request key. Expect one pending order, one deduction and an empty cart. Reject it and verify restored quantities exactly once. Repeat with a fresh file and approval, then fulfill through delivery. Only the delivered order contributes ₹280 to delivered value. A second customer cannot read either order or file.

## Additional acceptance cases

- An unrestricted order goes directly to CONFIRMED without a file. A mixed cart requires one file covering all restricted lines. Upload success means the file passed safety checks. A pending order cannot be packed before approval.
- If the reviewed pack, manufacturer, name, price or prescription requirement changes, require a fresh review. Two shoppers competing for the last pack cannot both succeed.
- A reviewer checks readability, applicable validity and coverage of every required product and quantity. Reject incomplete coverage with a customer-safe explanation. No partial approval. Keep review reasons free of clinical details.
- Dashboard queue counts cover all current orders. Report dates select orders by placement time, including the start and excluding the end. Display the time zone and distinguish delivered order value from payments collected.
