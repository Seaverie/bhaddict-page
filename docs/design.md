# Bhaddict backend design

## Architecture and delivery sequence

Kotlin on Spring Boot 4.2.0, with Java 26 for the build and Java 21 bytecode and APIs. Feature packages expose DTOs at HTTP boundaries. Local development uses a file-backed SQLite database with Flyway migrations, foreign keys enabled, and one pooled connection. PostgreSQL remains the production database. The cache and rate limiting interface uses Redis in production and memory in development and tests. Scheduled jobs use fenced leases. External provider calls happen outside database transactions. The design uses an outbox for email, SMS, Telegram, and low-stock notices. S3-compatible storage holds validated images.

Build and test in sequence: foundation, auth, users, catalog, search, cart and wishlist, inventory, promotions, checkout and orders, payments, shipping, returns and refunds, reviews, notifications, admin, operations. The foundation and auth have source and tests. Use Spring Boot-managed JUnit 6 and Zonky PostgreSQL for the default test suite. Run Testcontainers checks separately with the `docker` tag. See [pending launch work](pending-before-launch.md).

## Data boundaries

- Accounts own refresh sessions, addresses, carts, and wishlists. Guest carts have an opaque credential and merge only once at login. Location data uses province, district, and commune identifiers.
- Products belong to brands, categories, and collections. Variants are unique by SKU and product, size, and color. Product images and size guides have their own records. Variant balances, reservations, and inventory movements record allocation and release.
- Orders snapshot recipient address, line descriptions, currency, exchange rate, prices, discounts, and delivery fees. Coupon claims reserve global and shopper capacity transactionally. Preserve order and shipment event histories.
- Payment attempts own provider observations and review cases. Refunds link to the attributable payment and the case that authorized them. Returns reference order lines and record inspection. Verified buyer reviews reference delivered lines and pass through moderation.
- Admin actions write audit events. Notifications derive from outbox events. Reports group amounts by currency and show refunds separately.

The admin API can provision the initial administrator and change account roles. Role changes revoke the account's existing sessions. Admin HTTP mutations log a request start and completion with the authenticated actor, route template, request ID, and status. Sales reports use verified receipts and recorded COD collection for gross sales. They group settled refunds separately by currency and Phnom Penh business date.

Public and customer routes are under `/api/v1`, including `/auth`, `/me`, `/locations`, `/products`, `/cart`, `/checkout/quote`, `/orders`, and `/returns`. Use `/admin` routes for catalog and configuration management, stock adjustments, fulfillment, payment review, refunds, moderation, and reporting. Administrative mutations enforce role permissions and append audit history. Customer routes enforce ownership or possession of a scoped guest credential.

Profiles store display name and preferred language separately from account credentials. Each address belongs to one account and references a commune. The service checks the supplied district and province against that commune's ancestry. Public visitors can browse locations by parent, and administrators can add bilingual location records.

Catalog records use bilingual terms and one variant per size and color combination, with globally unique SKUs and decimal USD prices. Admin archive operations preserve identifiers for later order history. Image uploads validate and re-encode JPEG or PNG content before sending it to S3-compatible storage. An image becomes visible only after its upload succeeds. The development Flyway profile adds sample products.

## Checkout and access

Guest checkout requires single-use phone verification for both COD and KHQR. Bind verification to the normalized phone and guest session and consume it atomically with idempotent order creation. Give guests a scoped order credential. OTP verifies a phone and does not sign a customer in. Password authentication uses BCrypt and signed JWTs with rotating, hashed refresh tokens.

Auth serializes session rotation and password reset on the account row. Replaying a used refresh token revokes its family. Reset revokes all refresh sessions and increments the token version checked during JWT authentication. Guest proof consumption requires a caller transaction so it can commit with checkout. Auth's development SMS adapter writes messages to a local file; password reset uses configurable SMTP.

Guest carts return an opaque token on creation. Send it as `X-Guest-Cart` on subsequent cart requests and as `guestCartToken` in a password login request to merge. The login transaction locks and consumes the guest cart, sums eligible SKU quantities up to the per-line limit, and returns unmerged quantities with reasons. A replayed login cannot merge the same cart again. Wishlists are account-scoped and deduplicate products.

Promotions support a fixed USD discount or a percentage, a minimum subtotal, and a start and end time. One coupon applies to an order. The order records the dollar discount. Coupon claims lock the coupon before checking global and shopper capacity, and both held and used claims count against limits. Released claims restore capacity.

Catalog prices use USD. Phnom Penh delivery is USD 1.50 and provincial delivery is USD 2.50. The initial rate is 4,000 KHR per USD, editable by an admin. Snapshot the rate on each order. Round the final KHR total once to the nearest 100 riel using half-up. Invoice numbers use BH-YYYY-000001 with a Phnom Penh calendar year and a transactional annual counter.

Checkout requires an idempotency key within the account or guest cart scope. An identical replay returns the original order and its scoped guest order token. Checkout snapshots the delivery address and bilingual order lines, calculates prices and promotions on the server, and reserves stock before committing the order. COD commits stock and issues an invoice at confirmation. KHQR waits for verified payment. Phnom Penh fee selection recognizes the capital's two-digit and six-digit official codes. Clients send the scoped order token as `X-Guest-Order` for subsequent guest requests.

## Payment and inventory

Use the official KHQR SDK. Select the configured account type and require merchant ID and acquiring bank for merchant mode. Use BigDecimal throughout the application. If the SDK accepts only Double, convert in the adapter and verify the encoded amount by decoding the QR before persisting it.

Inventory tracks on-hand and reserved quantities per variant. Stock transitions lock variant rows in a consistent order, write movement history, and emit a durable low-stock event when available quantity crosses the configured threshold. Repeating a completed stock transition has no effect. Checkout will coordinate expired reservation release with the payment and order state changes.

Save the QR string, MD5 and expected amount, currency and account. Verify using the official MD5 endpoint. Confirm only on provider success and exact amount, currency and recipient match with a unique transaction hash. Lock the order, payment and inventory in the transition transaction. External checks and renewal requests run outside that transaction. Bootstrap the token from the environment, share rotated credentials securely across instances and alert administrators on failed renewal.

QR lifetime is 10 minutes. Perform a final lookup before expiry, retry inconclusive responses for up to 30 minutes after the deadline, and reconcile closed attempts for 24 hours after QR expiration. Every checkout hold release changes the order out of AWAITING_PAYMENT atomically. Row locks and stock constraints guard reservations and allocation.

For verified timestamps, compare transaction creation time against the interval from issuedAt minus clock tolerance (inclusive) to expiresAt plus clock tolerance (exclusive). Use a configurable tolerance with a proposed default of two seconds and a bounded maximum of five seconds. Synchronize production hosts with NTP and monitor clock offset. Persist provider creation, acknowledgment and application observation timestamps. Allow automatic late detection only after NBC or the acquiring bank verifies the timestamp contract and the original reservation is still active. Default automatic late confirmation to disabled. Missing or inconsistent cutoff evidence on late detection enters review.

The payment endpoint returns the active QR payload to the order owner or holder of its guest credential. Scheduled workers lease due MD5 checks with PostgreSQL row locks and apply results only if the lease still matches. The unique provider transaction hash prevents a receipt from confirming two orders. The renewal worker encrypts replacement credentials before saving them and records a durable operational alert on failure.

## Order and payment review

```mermaid
stateDiagram-v2
    [*] --> AWAITING_PAYMENT: KHQR
    [*] --> CONFIRMED: COD
    AWAITING_PAYMENT --> CONFIRMED: verified funds and active hold
    AWAITING_PAYMENT --> EXPIRED: definitive no payment
    AWAITING_PAYMENT --> CANCELLED: cancellation completed
    AWAITING_PAYMENT --> REVIEW_REQUIRED: mismatch or inconclusive deadline
    EXPIRED --> REVIEW_REQUIRED: new funds
    CANCELLED --> REVIEW_REQUIRED: new funds
    REJECTED --> REVIEW_REQUIRED: distinct unresolved funds
    REVIEW_REQUIRED --> CONFIRMED: verified funds and new stock allocation
    REVIEW_REQUIRED --> CANCELLED: refund approved
    REVIEW_REQUIRED --> REJECTED: decision recorded
    CONFIRMED --> PREPARING
    CONFIRMED --> CANCELLED: customer or admin
    PREPARING --> CANCELLED: admin with reason
    PREPARING --> SHIPPED
    SHIPPED --> OUT_FOR_DELIVERY
    OUT_FOR_DELIVERY --> DELIVERED
    OUT_FOR_DELIVERY --> DELIVERY_FAILED
    OUT_FOR_DELIVERY --> CANCELLED: admin after COD collection
    DELIVERY_FAILED --> CANCELLED: admin after COD collection
    DELIVERED --> CANCELLED: admin after COD collection
    DELIVERY_FAILED --> OUT_FOR_DELIVERY: retry
    DELIVERY_FAILED --> RETURN_TO_SENDER
```

Record customer cancellation as a durable fulfillment veto as soon as it is accepted. The shared confirmation transition enforces that veto even if the order later enters review. Funds found after customer cancellation may only be refunded. Persist review resolutions by provider and transaction hash, so replaying an already resolved transaction cannot reopen the order. A rejected order may reopen only for a distinct unresolved hash.

Admin cancellation in PREPARING requires an audited reason. Release active holds or restore previously committed unshipped quantities once. Paid cancellations atomically move payment to REFUND_PENDING and list a case in the admin refunds feed using the verified receipt or recorded COD collection. Approval and settlement remain separate admin actions. Admins can cancel collected COD after dispatch, with physical stock handled separately through shipment inspection. Cancellation and shipment transitions share the order lock. Payment review confirmation requires new allocation of every item and remains in review if stock is short.

```mermaid
stateDiagram-v2
    [*] --> PENDING: KHQR
    [*] --> COD_DUE: COD
    PENDING --> FINAL_CHECK: expiration or cancellation
    PENDING --> PAID: successful verification
    PENDING --> REVIEW_REQUIRED: mismatch
    FINAL_CHECK --> PAID: verified payment eligible for confirmation
    FINAL_CHECK --> EXPIRED: definitive no payment
    FINAL_CHECK --> CANCELLED: cancellation cleared
    FINAL_CHECK --> REVIEW_REQUIRED: mismatch or grace elapsed
    EXPIRED --> REVIEW_REQUIRED: new funds
    CANCELLED --> REVIEW_REQUIRED: new funds
    REJECTED --> REVIEW_REQUIRED: distinct unresolved funds
    REVIEW_REQUIRED --> PAID: approved and stock reacquired
    REVIEW_REQUIRED --> REFUND_PENDING: refund approved
    REVIEW_REQUIRED --> REJECTED: no attributable funds
    COD_DUE --> PAID: staff records collection
    COD_DUE --> COD_UNCOLLECTED: return to sender
    COD_DUE --> CANCELLED: void before dispatch
    PAID --> REFUND_PENDING: cancellation refund case or refund approval
    REFUND_PENDING --> PARTIALLY_REFUNDED: partial settlement
    REFUND_PENDING --> REFUNDED: full settlement
    PARTIALLY_REFUNDED --> REFUND_PENDING: further approval
```

## Shipping and after-sales

Staff manages shipment events and COD collection. Return to sender closes outstanding COD as uncollected. Prepaid returns to sender open a manual refund case. Exclude the original delivery fee when the customer refused delivery or could not be reached. Include it when the shop or carrier was at fault. Record the reason in the shipment history and refund calculation. Physical inspection determines quantities eligible to restock. Customer returns and exchanges are available within seven days of delivery for unworn items with tags.

Dispatch requires a preparing order and records the carrier and tracking number. Delivery and COD collection are separate staff actions. Shipment changes and returned parcel inspections acquire the order lock. Inspection requests use an idempotency key and cannot account for more units than the parcel contained. Only sellable units generate inventory movements.

Customer return requests identify one delivered order line and quantity. The seven-day window begins at the recorded delivery time. Staff approval and inspection are separate actions. The exchange path allocates an active size or color variant of the same product and records its new tracking number. A merchandise refund cap uses the item's share of the original discount and the order's saved rate. Admins approve and separately record settlement using a unique reference.

## Search and integrations

Search normalizes bilingual catalog names to NFC. PostgreSQL uses a pg_trgm index for English name substrings. Khmer search adds an indexed filter over three-character Unicode sequences that preserve combining marks, followed by a literal substring check. Short queries use the literal predicate alone. Exact names rank first. Size, color, and USD price filters apply to one variant at a time. Price sorting uses the lowest matching variant price and pagination uses a stable product ID tie-breaker. The test data includes real Khmer names, combining marks, and variant combinations. Confirm the query plan with the production locale before launch. Email uses configurable SMTP. SMS uses an interface with a development adapter. Choose and configure the real SMS provider before production launch.

A delivered, paid order line can supply one review. The customer or holder of that order's scoped guest credential may submit it. Public product pages show only published reviews. Edits restart moderation.

Order history, stock threshold events, and Bakong renewal alerts create notification outbox entries in the same database transaction. Notifications use customer language where available. Workers lease delivery rows, send outside the database transaction, and retry transient failures. Owners receive stock and Bakong alerts through configured Telegram credentials. Admins can retry exhausted deliveries.

## Recovery and launch verification

Automate nightly PostgreSQL base backups and continuous WAL archiving to encrypted, versioned offsite storage with a proposed 30-day recovery window. Test point-in-time recovery in isolation, initially against seeded data and monthly against backups. Validate restored inventory, payment constraints and invoice numbering with live outbound jobs disabled. Measure recovery time and recovered data lag against the proposed 60-minute and five-minute targets.

Use fixed Phnom Penh egress for initial deployment. Confirm the actual production access rule with NBC or the acquiring bank and test the authenticated payment lookup from the deployed IP. Verify the timestamp fields and keep automatic late confirmation off until verified. Select the SMS provider before launch.
