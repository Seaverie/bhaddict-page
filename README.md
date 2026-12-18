# Bhaddict backend

The current implementation covers authentication, profiles, catalog, search, cart, wishlist, inventory, promotions, checkout, payments, shipping, returns, refunds, reviews, notifications, and admin operations. See [the design](docs/design.md) and [the launch checklist](docs/pending-before-launch.md).

## Develop locally

Use a Java 26 JDK for Gradle. Java and Kotlin target Java 21 bytecode and APIs. Spring Boot manages JUnit 6. Normal tests start real PostgreSQL using Zonky. PostgreSQL starts as a local process, so run those tests as a regular user.

If the host prevents Zonky from starting PostgreSQL, set `BHADDICT_TEST_POSTGRES_URL` to a dedicated local PostgreSQL test server. Optional `BHADDICT_TEST_POSTGRES_USER` and `BHADDICT_TEST_POSTGRES_PASSWORD` provide credentials. The same tests create a fresh schema, apply Flyway migrations, and drop that schema on teardown.

| Task | macOS or Linux | Windows PowerShell |
|---|---|---|
| Test | `./gradlew test` | `./gradlew.bat test` |
| Local SQLite flow | `./gradlew test --tests '*SqliteDevelopmentTest'` | `./gradlew.bat test --tests '*SqliteDevelopmentTest'` |
| Docker-tagged tests | `./gradlew dockerTest` | `./gradlew.bat dockerTest` |
| Start | `./gradlew bootRun` | `./gradlew.bat bootRun` |

Local development uses the embedded SQLite JDBC driver and creates `bhaddict-dev.sqlite` in the working directory. Set `SQLITE_PATH` to use another file. Flyway applies the local migrations and loads sample catalog and inventory data. The app serves health probes under `/actuator/health` on port 8080.

The default development profile generates a random signing secret on first startup and reuses it from the Git-ignored `.bhaddict/dev-auth-secret` file. An explicit `AUTH_SECRET` overrides that file. For PostgreSQL and production, set `AUTH_SECRET` to at least 32 random bytes encoded as Base64.

Use the `postgres` profile with `DATABASE_URL`, `DATABASE_USER`, and `POSTGRES_PASSWORD` for a PostgreSQL development server. The main test suite uses Zonky's bundled PostgreSQL binaries. Local startup and the main suite work without Docker. The `prod` profile uses the PostgreSQL migrations and Redis.

### Live Bakong smoke test

From the repository root on Windows, run `.\gradlew.bat bakongLiveTest --console=plain`. On macOS or Linux, run `./gradlew bakongLiveTest --console=plain`. The dedicated task runs the `live` tag. The regular `test` task excludes it.

The test reads the root `.env` directly. Set `BAKONG_TOKEN`, `BAKONG_ACCOUNT_ID`, and `BAKONG_ACCOUNT_TYPE` there, along with `BAKONG_MERCHANT_ID` and `BAKONG_ACQUIRING_BANK` for a merchant account. It also reads `BAKONG_BASE_URL`, `MERCHANT_NAME`, and `MERCHANT_CITY` when present. The file is read as key/value data and does not need to be sourced.

After the first unpaid response, open `build/bakong-live.png` on the computer and scan it with your banking app. Approving the 100 KHR payment transfers real funds to the configured account. Pay before the printed expiry. The test polls automatically, writes sanitized observations to `docs/bakong-sample.md`, and removes the PNG when it finishes. Each run with an initial observation replaces the previous sample.

The test polls every 30 seconds. If Bakong returns error code 17, it stops. Follow Bakong's instruction to try again the next day. If you already approved the payment, keep your bank receipt and look up the saved QR before paying again. Runs that display a QR save its MD5 to `build/bakong-live.md5`. In PowerShell, set `$env:BAKONG_LIVE_LOOKUP_ONLY = '1'`, run the same Gradle command for one lookup, and then run `Remove-Item Env:BAKONG_LIVE_LOOKUP_ONLY` to reset the mode. Lookup-only mode appends the result to the sample and does not issue a QR.

The default development profile uses an in-memory cache and rate limiter and writes SMS messages to `build/dev-sms/`. Configure SMTP for password reset and email notifications. Use `AUTH_CORS_ORIGINS` for a comma-separated browser origin allowlist. Production SMS uses `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, and `TWILIO_MESSAGING_SERVICE_SID`. [Twilio Message API](https://www.twilio.com/docs/messaging/api/message-resource)

## Store setup

1. Set `BHADDICT_BOOTSTRAP_ADMIN_EMAIL` and `BHADDICT_BOOTSTRAP_ADMIN_PASSWORD` before the first start. Remove them once the administrator exists.
2. Open `/swagger-ui.html` or import [the Postman collection](docs/Bhaddict.postman_collection.json). Log in and use the bearer token for admin requests.
3. The local sample catalog includes two products with stock and one Phnom Penh delivery path. Import the store's delivery locations before opening production checkout. [Cambodia Gazetteer](https://db.ncdd.gov.kh/gazetteer/view/district.castle?ds=1201)
4. Configure the S3 bucket, endpoint and public image base URL for upload. Provision AWS SDK credentials through the deployment environment.
5. Provide Bakong credentials and choose `INDIVIDUAL` or `MERCHANT` to issue live KHQR. Set a separate Base64-encoded 32-byte `BAKONG_CREDENTIAL_KEY` for encrypted token renewal. Leave automatic late confirmation disabled pending the launch checks.

## Containers

Copy `.env.example` to `.env` and provide an `AUTH_SECRET`. `docker compose up --build` starts the development app and keeps SQLite in the app data volume. Add the `postgres` and `redis` Compose profiles when provisioning those services. An app container using the Compose database connects to `jdbc:postgresql://postgres:5432/bhaddict`. A production deployment uses the `prod` profile with provisioned PostgreSQL, Redis, S3, SMTP, SMS, and Bakong credentials. The production API documentation endpoints are disabled unless `OPENAPI_ENABLED=true`.
