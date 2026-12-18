# Bhaddict backend status

Updated 17 December 2026 after the checkout diagnostics pass.

| Module | Status |
|---|---|
| Auth | Finished and tested with test delivery adapters |
| Users | Finished and tested. Saving an address requires login, matching location IDs, and recipient details. Phone verification is separate. |
| Catalog | Finished and tested with test object storage |
| Search | Finished and tested |
| Cart and wishlist | Finished and tested. Guest and account cart writes accept the variant ID from product detail. The storefront replaces stale guest cart cookies after `CART_NOT_FOUND`. |
| Inventory | Finished and tested |
| Promotions | Finished and tested |
| Checkout | Finished and tested |
| Payments | Offline implementation tested. Live Bakong verification pending |
| Shipping | Finished and tested |
| Returns and refunds | Finished and tested |
| Reviews | Finished and tested |
| Notifications | Delivery and retry tested offline. Live providers pending |
| Admin | Tested for approved operations. Zone creation and deletion are outside the fixed-zone implementation |

## 1. Payments

The existing module had QR expiry, late-payment, duplicate-hash, and cancellation coverage. Missing offline work was wrong-amount and concurrent-worker coverage, immediate scheduling of a cancellation check, enforcement of the 24-hour reconciliation cutoff for delayed jobs, and a bounded Bakong response body read. These are implemented. All five payment tests passed on PostgreSQL 14.22. [PaymentService](../src/main/kotlin/kh/bhaddict/payments/PaymentService.kt) · [BakongHttp](../src/main/kotlin/kh/bhaddict/payments/BakongHttp.kt) · [Payment tests](../src/test/kotlin/kh/bhaddict/PaymentsPostgresTest.kt)

Live Bakong lookup and renewal, deployed-IP access, production account type, and timestamp semantics still require real credentials and confirmation. Automatic late confirmation defaults to off.

The tests retain the customer-cancellation veto, review reopening for a new receipt hash, and admin cancellation during preparation. The clock tolerance remains configurable with a two-second default and a five-second maximum. [Payment settings](../src/main/kotlin/kh/bhaddict/payments/BakongSettings.kt)

## 2. Admin

Added these missing routes under `/api/v1/admin`:

- `GET /locations` and `GET/PATCH/DELETE /locations/{id}`. Deletes protect locations referenced by children or saved addresses.
- `PATCH /users/{id}` for profile fields. Role changes retain their separate route.
- `GET /products/{id}/variants` and `GET /products/{id}/variants/{variantId}`.
- `GET /products/{id}/images` and `GET/PATCH /products/{id}/images/{imageId}`.
- `GET/PATCH /shipments/{id}` for tracking detail and corrections.
- `POST /orders/{id}/transitions` for preparing or cancelling. Staff retain the existing preparing and fulfillment routes.
- `GET /shipping-zones`, `GET /shipping-zones/{zone}`, and `GET/PATCH /shipping-rates/{zone}`.
- Partial `PATCH` updates for catalog terms, products, variants, promotions, and coupons alongside their existing PUT routes.

Customer and staff restrictions are exercised on SQLite for location edits and deletion, user profile edits, tracking edits, shipping rates, order transitions, and product and promotion patches. Shipping zones remain fixed to the approved Phnom Penh and provinces model. The design's generic shipping-zone create and delete routes remain absent. [SQLite integration test](../src/test/kotlin/kh/bhaddict/SqliteDevelopmentTest.kt)

## 3. Image upload

Failed and stale uploads stay hidden and are removed by the recovery job. Failed deletes retain a cleanup record and retry. An S3 request has a 30-second time limit. PostgreSQL failure-injection tests and the SQLite workflow passed. Live S3 still needs verification. [CatalogMedia](../src/main/kotlin/kh/bhaddict/catalog/CatalogMedia.kt) · [Catalog tests](../src/test/kotlin/kh/bhaddict/CatalogPostgresTest.kt)

## 4. Notifications

Production SMS uses a configurable Twilio Messaging Service. Local development keeps its file adapter. Order and owner notifications use the durable queue with backoff and admin retry after exhausted attempts. Owner alerts stay queued while Telegram is unconfigured. SQLite retry and offline Twilio request tests passed. No live messages were sent. [Twilio provider](../src/main/kotlin/kh/bhaddict/notifications/TwilioSmsSender.kt) · [Notification service](../src/main/kotlin/kh/bhaddict/notifications/NotificationService.kt) · [Twilio Message API](https://www.twilio.com/docs/messaging/api/message-resource)

The dev checkout test verifies that all three Cambodian phone formats write OTP files under `build/dev-sms` without logging the codes. Set `BHADDICT_REQUEST_LOG_ENABLED=true` in dev for one log line per request. Add `BHADDICT_REQUEST_LOG_DETAILED=true` for error types, safe messages, and validation field names. Match the request ID to the API error body or `X-Request-ID` header.

## 5. Database and tests

The database version alignment was withdrawn. SQLite is the local application default. The main suite uses Zonky's original PostgreSQL binaries. The existing Docker files and opt-in container test remain in place, with verification deferred. [Build](../build.gradle.kts) · [Launch checklist](pending-before-launch.md)

The main Gradle suite passed all 39 tests with zero failures or skips. Twenty-eight used PostgreSQL 14.22, two used SQLite, and nine needed no database. The verification run started Zonky's PostgreSQL binaries directly and used `BHADDICT_TEST_POSTGRES_URL`. The frontend unit suite passed all 23 tests. Docker was not run.

## 6. Remaining production checks

Use the [pending launch checklist](pending-before-launch.md) for live providers, Docker and Java 21 runtime validation, backups and recovery, production location data, and final Bakong deployment checks.

[GitHub CI/CD](cicd.md) now configures Java 21 runtime tests, a PostgreSQL 17 comparison, and Docker-tagged tests. Hosted results and deployment approval settings are pending. The last completed local backend suite passed 44 tests on SQLite and PostgreSQL 14.22 with Java 26.
