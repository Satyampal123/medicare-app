# 07 · Security rules

These are planned implementation and release checks. No control has been deployed yet.

## Identity and bearer tokens

- Trim and lowercase email before uniqueness checks. Passwords are never trimmed. Require 15 or more characters (Java and Angular count UTF-16 units), at most 72 UTF-8 bytes and nonblank content. Reject excess bytes before BCrypt. Use Spring Security BCrypt with random salt and cost 12. See [OWASP password storage guidance](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html).
- Registration always creates CUSTOMER. Provision initial administrators through a restricted operator process with no default password. Require administrator MFA before live use and specify the challenge contract before rollout.
- Login uses a generic failure for unknown users, incorrect passwords and disabled accounts. Plan rate limits per account and source before public deployment. MFA and rate limiting are outstanding release gates.
- Under restricted operator access, independently verify the intended administrator, create a regular account with its owner and promote only the verified ID in MySQL. Set role to ADMIN and increment version in the same transaction. Record the approval and require fresh login. No seeded credentials or public elevation endpoint.
- JWT_SECRET is an external Base64 key of at least 32 random bytes. Use separate keys per environment. Rotate by replacing the key and restarting all instances together, invalidating existing access. Require HTTPS outside local tests. Use HS256 with issuer medicare, audience medicare-api, user ID subject, random token ID, issued time, expiry and account version. Lifetime is 15 minutes with no refresh token.
- Spring Security's bearer filter verifies signatures and time limits. Load active account and current role from MySQL and match version on every authenticated request. Logout increments version for all devices. Increment version on role, password or activation changes.
- Only explicit Authorization headers authenticate. Disable session cookies, form and Basic authentication. CSRF protection is disabled for this stateless API. Reassess before adding ambient credentials. Keep cross-origin access disabled. Angular stores tokens only in memory, clears access on expiry or a protected 401, and requires login after reload. A failed network logout clears local access but cannot guarantee server revocation.

## Authorization and input

Only ADMIN may create medicines through `POST /api/v1/admin/medicines`. Resolve the actor from the authenticated administrator and use the server-generated request UUID for both the response and the MEDICINE_CREATED success audit. Commit the medicine and audit atomically. Reject client-supplied identities, stock, activity, version and image fields. Keep image keys private and return a null image URL. Do not log request bodies, credentials or private storage identifiers.

Deny by default. Allow anonymous registration and login POSTs and public GETs for category and medicine listings, numeric medicine details and explicitly permitted Swagger UI and OpenAPI resources. Invalid bearer tokens still fail authentication. Check roles in Spring Security and ownership inside services. Use principal-derived customer IDs. Return 404 for another customer's resource. An administrator may review only a linked pending file. Log every file access attempt and administrative mutation.

ADMIN medicine PATCH uses the existing numeric route and trusted current identity. At READ COMMITTED, lock the medicine first and compare its expected version. Lock and recheck the effective category for every move or final active state, including active no-ops. Never explicitly lock the old category on a move. Inactive same-category edits and deactivation without a move need only the medicine lock. No automatic retries.

After validation, flush a real change once. In the same transaction write at most one event per changed group, in order. Use `MEDICINE_METADATA_UPDATED` for text, category or prescription changes, `MEDICINE_PRICE_CHANGED` for price and `MEDICINE_ACTIVATED` or `MEDICINE_DEACTIVATED` for activity. Use the authenticated administrator, medicine ID and server correlation UUID. Any failure rolls back the entire edit and all events. Never include private image keys or submitted metadata in audits. No audit for a true no-op.

Before a manual medicine edit, verify the intended fixture ID and SKU against the admin listing. A matching version alone cannot identify the intended fixture. For an approved correction, use the existing PATCH endpoint with the current version and preserve prior versions and audit events. Correlate the corrective events with the response request ID.

Only ADMIN may POST a stock adjustment. At READ COMMITTED lock the medicine for writing, check the expected version and validate the resulting balance using widened arithmetic. A pure adjustment needs no category lock. Resolve the current administrator on the server. Flush the stock change, append and flush one immutable ADJUSTMENT movement, then write STOCK_INCREASED or STOCK_DECREASED against the medicine with the same administrator and the server request UUID. All three writes commit or roll back together. Keep reasons in the ledger and out of audit payloads and logs. Never rewrite movements or automatically retry adjustments. Confirm both ID and SKU before every manual adjustment.

Only ADMIN may GET `/api/v1/admin/medicines/{id}/movements`. Authenticate and authorize before validating input. Keep the numeric path reservation and default denial for other paths and methods. Include historical records regardless of medicine or category activity. Use a read-only repeatable-read snapshot without write locks or business audits. Return only the eight documented movement fields. Expose actor IDs only, keep reasons out of logs and exclude movement history from public responses.

Validate request lengths, numeric bounds and allowed fields. Use parameterized persistence queries. Render strings as text, avoid unsafe HTML and restrict image origins. Apply a restrictive Content Security Policy, frame protection, nosniff, HSTS on production HTTPS and no-store on private responses. Limit request sizes at proxy and application.

## Prescription handling

Follow the [OWASP file upload guidance](https://cheatsheetseries.owasp.org/cheatsheets/File_Upload_Cheat_Sheet.html). Accept one PDF, JPEG or PNG up to 5 MiB. Match extension, detected signature, parser result and declared type. Reject encrypted, malformed or active-content documents. Bound decoding resources. Generate opaque object keys and discard original filenames.

Quarantine outside public paths, scan with a private malware scanner and fail closed on unavailability. Encrypt storage and backups. Serve authorized downloads as attachments with safe generated names. Never expose storage keys, permanent public links or uploaded content to analytics. Review against the complete order. Only qualified authorized personnel may make real dispensing decisions.

## Operations and release gates

- Separate runtime and migration database privileges. Store secrets in managed configuration outside source control. Rotate secrets and restrict access to backups and logs.
- Omit passwords, tokens, addresses, prescription contents and request bodies from logs. Protect audit records against modification. Monitor failed logins, denied downloads, unusual stock changes and scan failures.
- Before live data, define jurisdiction, dispensing authority, privacy notices, retention periods, deletion exceptions, backup expiry and incident response with appropriate reviewers. Implement scheduled orphan cleanup and approved purging. Test restoration and prevent purged files from reappearing.
- Verify framework support and dependency patches before deployment. Test unauthorized and cross-account requests, invalid bearer rejection, suspension, scanner outage, disguised files, rate limits, token expiry and audit redaction. Resolve release blockers before exposing real data.

## Review and retention safeguards

For synthetic development data, ADMIN is the review role. Before live review, define how reviewer qualifications are verified, recorded and revoked. Enforce eligibility on the queue, file access and decision endpoints. Keep live review disabled until this control is tested.

Never purge a pending order's file. Serialize cleanup and attachment on the prescription row, recheck linkage, and mark eligible records unavailable before deleting the object. Set purged_at only after confirmed deletion. Retry failed deletions and reconcile missing objects. For this workflow add nullable prescriptions.purge_started_at as defined in the [schema](03-database-design.md). Deny reads and selection once cleanup starts. Return 410 to an authorized owner during or after purge.
