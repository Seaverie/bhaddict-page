# Security

## Stored data

Passwords use BCrypt with cost 12. Refresh tokens, password reset secrets, guest order tokens, and guest checkout proofs are stored as hashes. Phone OTPs are stored as challenge-specific HMACs. Login locks the email identifier for 15 minutes after five failed passwords. Auth and checkout routes also have request limits. OTP issuance is capped at three sends in ten minutes and eight per day per phone, and ten sends per minute and thirty per day per IP.

Guest order tokens expire 30 days after placement. Order, payment, and tracking reads do not rotate the credential. Guest order status omits the address and event notes. Viewing `/api/v1/orders/{id}/address` or the invoice, cancelling, or creating a return can rotate the credential. Save the replacement `X-Guest-Order` response header when present. The prior token stays valid for two minutes. A request using it receives the same replacement during that window, including a status poll after a lost response.

To recover access, call `/api/v1/auth/otp/request` and `/api/v1/auth/otp/verify` without an account bearer token. Use the phone number from checkout and the same guest session in both calls. Generate the session from 32 random bytes encoded as unpadded Base64URL. Submit that `guestSession` and the returned `checkoutProof` as `phoneProof` to `POST /api/v1/orders/{id}/guest-recovery`. Save the returned `guestOrderToken`. The proof is single use. Recovery revokes both old tokens immediately and is available during the original 30-day access period.

AES-256-GCM protects account email and verified phone, challenge destinations, display names, saved addresses, order delivery snapshots, notification recipients, return details, shipment tracking and notes, order notes, review text, KHQR payloads and recipient accounts, and renewed Bakong credentials. Each write uses a fresh random nonce. Ciphertexts include a key ID and authenticate the encryption purpose and key ID. Account email and verified phone use separate HMAC lookup columns. Guest coupon limits use a keyed phone lookup. Order identifiers, catalog data, shipping regions, totals, and settlement references remain available to database queries.

Accounts reuse a verified phone at checkout. The latest account to complete OTP owns verification for that normalized number, and the previous account's verification is cleared. Saving or editing a delivery address does not change the account's verified phone. A different delivery phone requires its own OTP. Local and international forms of the same Cambodian number match. `GET /api/v1/me` returns `phoneVerified` and `phoneVerifiedAt`.

Guest OTP verification sets the signed, HttpOnly `bh-verified-phone` cookie. Send it with checkout quotes and orders. The database stores the credential digest, phone HMAC, expiry and revocation timestamp. `BHADDICT_GUEST_PHONE_TRUST_DAYS` defaults to 90. Successful guest order recovery revokes all existing guest phone credentials for that number and clears the browser cookie. A phone with an expired cookie or a cookie bound to another number needs OTP.

`POST /api/v1/checkout/quote` returns `phoneVerified` for the selected delivery phone. If order placement returns `PHONE_PROOF_REQUIRED`, request and verify a new OTP and submit its `checkoutProof` as `phoneProof`. Checkout requires this single-use proof after the checkout or coupon limiter fires, or once the phone has eight orders or the IP has twenty orders in an hour. The counts use HMAC lookups. IP checks use the servlet remote address. Behind a proxy the default is the proxy's address. To use client IPs, configure trusted proxy handling on the server and make the proxy replace client-supplied forwarding headers. Phone security events record the event name, account ID when applicable, and phone HMAC.

Password-reset confirmation requires the emailed token plus a fresh six-digit `code`. For an account with a verified phone the code arrives by SMS. For accounts without a verified phone the code arrives by email. Login uses email and neither profile API changes the login email.

Auth and provider code logs status, identifiers, and error types. Keep SQL parameter, HTTP wire, mail debug, request-body, and header logging disabled. Local development SMS writes test deliveries under ignored `build/dev-sms`. Delete those files after use and never enable that adapter in production.

## Keys and recovery

Inject `PII_ENCRYPTION_KEYS`, `PII_ACTIVE_KEY_ID`, `PII_LOOKUP_KEY`, `BAKONG_ENCRYPTION_KEYS`, `BAKONG_ACTIVE_KEY_ID`, and `AUTH_SECRET` through the production secret manager. Use separately generated 32-byte Base64 material for each encryption or lookup key. A key ring is a comma-separated list of `id:base64` entries. Keep the initial `BAKONG_TOKEN` in the secret manager. `BAKONG_CREDENTIAL_KEY` is needed only to decrypt renewed tokens already sealed in the old format. Local development can derive purpose-specific keys from its persistent ignored development auth secret. Keep that local file if you want to retain access to existing local data.

Default SQLite development needs no key environment variables. Keep `.bhaddict/dev-auth-secret` for existing local data. The optional PostgreSQL profile needs a persistent `AUTH_SECRET`. Production refuses to initialize if any of the six key variables above is missing or invalid. For a new deployment, generate the keys into PowerShell environment variables without printing them:

```powershell
function New-BhaddictKey {
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    [Convert]::ToBase64String($bytes)
}
$env:AUTH_SECRET = New-BhaddictKey
$env:PII_LOOKUP_KEY = New-BhaddictKey
$env:PII_ACTIVE_KEY_ID = 'pii-v1'
$env:PII_ENCRYPTION_KEYS = "$($env:PII_ACTIVE_KEY_ID):$(New-BhaddictKey)"
$env:BAKONG_ACTIVE_KEY_ID = 'bakong-v1'
$env:BAKONG_ENCRYPTION_KEYS = "$($env:BAKONG_ACTIVE_KEY_ID):$(New-BhaddictKey)"
```

Import these values into the deployment secret manager through its protected interface. Use the same keys across instances and restarts. For an existing deployment, follow rotation instead of regenerating them. The application reads process environment variables. A local `.env` file is not loaded by Gradle `bootRun` automatically.

1. Back up each key ring, its active ID, the lookup key, and JWT secret in a separate encrypted secret-manager backup with restricted recovery access. Record the database backup ranges that require each key ID.
2. Distribute the new read key to every instance before writing with it. Switch the active ID together across the fleet, using a controlled restart to avoid mixed active writers. Keep retired read keys available during the rollout.
3. Startup migrates legacy fields. The rotation jobs re-encrypt old values in batches. Verify no affected rows use the retired ID before removing it from the running application. Retain retired keys in the recovery archive until every backup and WAL segment that needs them has expired.
4. Rotate the HMAC lookup key during a maintenance window. Stop writes and all application instances. With a controlled database administrator account, set `account.email_lookup` and `account.phone_lookup` to NULL and set `coupon_claim.shopper_lookup_version` to 0. Inject the new lookup key and start one instance to rebuild the lookups. Confirm login and guest coupon limits before reopening traffic.
5. Restore a database backup to an isolated host. Restore the matching keys over the secret-manager channel, then verify account lookup and decrypt sampled records without printing them. Keep restored secrets and database backups separate.

## Server and verification

The production app requires HTTPS certificate and private key files, PostgreSQL `sslmode=verify-full`, Redis `rediss://`, verified SMTP STARTTLS, and exact HTTPS CORS origins. Swagger is disabled and denied in production. Health exposes status only. Metrics require the admin role. Use the real certificate paths and matching Flyway credentials. For a new Flyway role, generate its password once and provision the role with that same value:

```powershell
$env:HTTPS_CERTIFICATE = 'file:C:/secure/bhaddict/certificate.pem'
$env:HTTPS_PRIVATE_KEY = 'file:C:/secure/bhaddict/private-key.pem'
$env:DATABASE_MIGRATION_USER = 'bhaddict_migrator'
$env:DATABASE_MIGRATION_PASSWORD = New-BhaddictKey
```

The Gradle test suite compares the published OpenAPI operations with `route-access.tsv`, exercises each route with anonymous, customer, staff, and admin requests, and tests known foreign order IDs separately. Updates to the API need a matching access rule. The application denies API requests that do not match a declared rule.

Run Flyway as a separate migration role that owns only the application schema. Give the runtime role CONNECT, schema USAGE, required table DML, and sequence USAGE. Revoke schema CREATE from PUBLIC on the application schema if it was granted by default. Keep the Flyway history table, administrative role management, DDL, and unrelated schemas beyond runtime grants. Encrypt disks and snapshots that hold database files, WAL, backups, or application secrets. Old backups and dead PostgreSQL tuples may still contain legacy plaintext.

Run `secretScan` with Gitleaks installed in a complete Git checkout. Run `dependencyVulnerabilityScan` with the OWASP Dependency-Check CLI on PATH, or set `DEPENDENCY_CHECK_CLI`. The dependency scan uses the resolved runtime graph and fails at CVSS 7. Both tasks are explicit so offline application and test builds continue to work.
