# 05 · Angular frontend guidelines

Use Angular 17 standalone components, TypeScript strict mode, HTML5, reactive forms, Angular Router and HttpClient. Use only normal CSS3. No Tailwind, Bootstrap, Angular Material or Sass.

## Proposed src/app structure

| Directory | Routes | Main components and services |
|---|---|---|
| core/ | All | Role guards and bearer interceptor, API configuration |
| layout/ | Public and admin shells | StoreHeader, SearchBar, StoreFooter, AdminNav, AdminShell |
| shared/ | Reusable views | MedicineCard, Money, QuantityControl, Pagination, EmptyState, LoadingState, FormError, StatusBadge |
| features/auth/ | /login, /register, /admin/login | LoginComponent (shared admin view), RegisterComponent, AccountComponent (/account and /admin), AuthService |
| features/catalog/ | /, /medicines, /medicines/:id | HomePage, MedicineListPage, CategoryFilter, MedicineDetailPage, CatalogService |
| features/cart/ | /cart | CartPage, CartLine, CartSummary, CartService |
| features/prescriptions/ | /prescriptions | PrescriptionListPage, PrescriptionUpload, PrescriptionPicker, PrescriptionService |
| features/checkout/ | /checkout | CheckoutPage, AddressForm, OrderReview |
| features/orders/ | /orders, /orders/:id | OrderHistoryPage, OrderDetailPage, TrackingTimeline, OrderService |
| features/admin/ | /admin, /admin/reports | DashboardPage, ReportsPage, ReportingService |
| features/admin/catalog/ | /admin/medicines, /admin/categories, /admin/inventory | MedicineEditor, CategoryEditor, InventoryPage, AdjustmentForm |
| features/admin/customers/ | /admin/customers, /admin/customers/:id | CustomerListPage, CustomerDetailPage |
| features/admin/orders/ | /admin/orders, /admin/orders/:id, /admin/prescriptions | OrderQueue, FulfillmentPage, ReviewQueue, PrescriptionReview |
| shared/pages/ | /forbidden and wildcard | ForbiddenPage, NotFoundPage |

Lazy-load feature routes. Guard cart, uploads, checkout and orders for customers. Guard admin routes except admin login for admins. Redirect on missing or expired in-memory access. Keep return URLs internal. Place typed admin clients beside their feature.

## Storefront design

- Use original MediCare branding, a white header with a prominent medicine search, category navigation, account and cart actions. Use deep teal #075E54 for primary actions, dark ink #172B33 for text and pale gray #F5F8F8 for backgrounds. Reserve red for errors and pair color with text.
- Define global CSS custom properties for color, spacing, typography and focus outlines in src/styles.css. Scope feature styles to components. Use a system font, 16px body text, 8px spacing rhythm and a centered 1200px content area.
- Show pack image or neutral placeholder, name, strength where supplied in the name, pack size, manufacturer, prescription badge, INR price and stock action. Avoid unverified treatment claims. Keep prices and actions aligned across cards.
- Use mobile-first Grid and Flexbox. Start with one column, expand as cards fit, and split checkout into form and summary on wide screens. At narrow widths move search to its own row and collapse filters. Keep tables scrollable with labeled headers.
- Support keyboard navigation, visible focus, labeled inputs, semantic headings, image alternatives, status announcements and accessible dialogs. Target WCAG 2.2 AA. Test at 320, 768 and 1440 CSS pixels and 200% zoom.

## Interaction and testing

Persist search, category and page in URL query parameters. Debounce input and cancel stale searches. Show loading, empty, error and retry states. Keep cart and session state in memory and refresh from the API. Clear private state on logout. Never persist files or delivery data in browser storage.

Use server totals. Show stale prices before reconfirmation. Prevent double submit and reuse the placement key after ambiguous network failures. Offer tracking immediately after success. Test guards, validation, keyboard flows, HTTP failures, prescription-required checkout and admin review with component and browser tests.

## Client responsibilities and compatibility

- AdminCatalogService handles medicine and category editors. InventoryService handles balances, adjustments and history. AdminCustomerService handles customer search and suspension. AdminOrderService handles queues and transitions. PrescriptionReviewService retrieves protected files and submits decisions. CheckoutPage uses CartService, PrescriptionService and OrderService.
- Use relative /api/v1 URLs through the same origin. AuthService holds a short-lived JWT in memory. The interceptor attaches it only to protected relative API requests. Keep the reviewed quote immutable until reconfirmation and display CLEAN as upload accepted, separate from clinical approval.
- Angular 17 is [outside LTS](https://angular.dev/reference/versions). Retain the requested major unless the user approves a change. For 17.3.x the historical compatibility ranges are Node.js ^18.13.0 or ^20.9.0, TypeScript >=5.2.0 and <5.5.0, and RxJS ^6.5.3 or ^7.4.0. Review support risk before setup and resolve it before production.
