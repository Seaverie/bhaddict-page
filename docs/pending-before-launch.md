# Pending before launch

- Verify the GitHub CI Java 21 test run, PostgreSQL 17 comparison, and Docker-tagged tests. Run the application and deployment smoke checks on the production Java 21 runtime.
- Enable GitHub environment reviewers and branch protection, connect the deployment adapter, and verify publishing, smoke checks and rollback in staging. [CI/CD setup](cicd.md)
- Validate the existing [Dockerfile](../Dockerfile), [.dockerignore](../.dockerignore), [Compose configuration](../compose.yaml), and [Docker-tagged smoke test](../src/test/kotlin/kh/bhaddict/DockerPostgresTest.kt) on a Docker host before launch. These are outside local startup and the main suite.
- Select the production PostgreSQL version and confirm the Khmer search query plan with its deployment locale.
- Provision automated PostgreSQL base backups and continuous WAL archiving, then run and measure the isolated point-in-time restore drill.
- Follow the [security deployment guide](security.md). Provision separate runtime and migration roles, HTTPS certificates, trusted PostgreSQL/Redis certificates, and SMTP STARTTLS. Encrypt host disks, WAL, and backups.
- Provision distinct production keys in the secret manager. Rehearse key rotation and a database restore before opening traffic. Restrict legacy plaintext backups and verify their retention and disposal.
- Run the Gradle secret and dependency scans in a full Git checkout with the CLIs installed. This workspace has no Git history, Gitleaks, or Dependency-Check.
- Update storefront and mobile clients to keep polling with the current guest token, save any replacement header, and implement phone OTP recovery. Verify production HTTPS, Swagger denial, and admin-only metrics on the deployment host.
- Synchronize deployment hosts through NTP and monitor clock offset.
- Verify the production Bakong MD5 timestamp meanings and availability with NBC or the acquiring bank. Keep automatic late confirmation disabled until verified.
- Confirm the Bakong production egress, allowlisting, and daily reset time. Verify the production MD5 list endpoint and token access from the exact deployment IP. The local budget resets at Cambodia midnight, and error 17 pauses requests for 24 hours.
- Confirm the production SMS provider. If using the available Twilio adapter, provision its Messaging Service, confirm Cambodian carrier delivery, and test live OTP and SMS notifications.
- Verify live S3 image upload, SMTP password resets, and Telegram owner alerts using the provisioned services.
- Select the provisioned Bakong account type. For a merchant account, configure the merchant ID and acquiring bank.
- Confirm whether to extend the fixed two-zone delivery model before publishing the admin client contract. Zone fees are editable and zone creation and deletion require a delivery policy decision.
