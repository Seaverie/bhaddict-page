# GitHub Actions

Keep the backend and `bhaddict-frontend/` in the same GitHub repository. The root workflows expect both directories in the checkout.

- **CI** runs on pushes and pull requests. The backend builds on Java 26, runs its suite on Java 26 and Java 21, repeats the main suite against PostgreSQL 17, compares JUnit outcomes in the job summary, and runs the Docker-tagged tests. The frontend job runs Oxlint, TypeScript, Vitest, and both production builds. Playwright runs the existing fixture suite and a separate browser smoke test with both apps connected to the real dev backend and SQLite. Failed runs upload reports.
- **Security** runs Gitleaks with full Git history and redaction, npm audit at high severity, Trivy against resolved backend JARs, and CodeQL for Kotlin and TypeScript. Enable code scanning for the repository. Private repositories need the applicable GitHub Code Security entitlement. Dependabot checks Gradle, npm, and Actions weekly.
- **Publish images** runs for version tags. It builds and scans each image before publishing that image to GHCR. Each gets the release version and `sha-<full commit SHA>`. Verify all three images exist before dispatching a deployment.
- **Deploy approved release** runs only from manual workflow dispatch on the default branch. It targets either staging or production. The included smoke and rollback runner stops at the marked placeholder until a host adapter is installed.

## GitHub setup

CI and publishing require no user-added GitHub secrets. GHCR uses the job's scoped `GITHUB_TOKEN`. Keep Bakong credentials on the deployment host. CI excludes live tests and uses no Bakong token. Never enable sending secrets or write tokens to fork pull request workflows.

Create the `staging` and `production` environments. Require reviewers on each environment, prevent self-review and administrator bypass where supported, and restrict deployment branches to `main`. These settings are required before connecting an adapter. Private repositories need a GitHub plan that supports required reviewers. [GitHub environment settings](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments)

Set these variables in each environment's GitHub settings.

| Name | Value |
| --- | --- |
| `BACKEND_HEALTH_URL` | HTTPS URL ending in `/actuator/health` |
| `STOREFRONT_SMOKE_URL` | HTTPS URL for the storefront page |
| `ADMIN_SMOKE_URL` | HTTPS URL for the admin sign-in page |

Allow the runner to reach these URLs. The deployment adapter defines any host-specific credentials. Prefer environment-scoped OIDC and grant `id-token: write` only to the deploy jobs if the selected host needs it. Keep database credentials, app keys, and provider credentials in the host's secret store.

Protect `main` with required pull requests, reviews, and passing `backend`, `frontend`, `end-to-end`, `security`, and both `codeql` checks. Require up-to-date branches, block force pushes, and require review for changes under `.github/`. Restrict creation and updates of `v*` tags to release managers.

## Release and rollback

After CI passes on main, tag that commit with a new version such as `v0.1.0` and push the tag. Verify publishing succeeded for all three packages. Dispatch staging with the release tag, approve it, and verify the smoke result. Dispatch production separately and have a reviewer approve it. Keep prior images available and never reuse a published release tag.

Add `.github/scripts/deploy-target.sh` when the host is chosen. Implement `current <environment>` to print only the last active tag, or an empty line for the first deploy. Implement `apply <environment> <tag>` to validate, pull, and activate all three GHCR images for that tag. It must be safe to retry, reject unavailable or mismatched images, and return nonzero on failure. Configure the runtime API origin for both frontends on the host. The runner checks backend health reports `UP` and both pages return HTTP 200. It re-applies the previous tag and checks it again if deployment or smoke fails.

Use expand/contract Flyway changes. Add compatible schema first, deploy code that tolerates old and new data, backfill separately, then remove old structures in a later release after the rollback window. Pin a pre-deploy backup or PITR point and test the previous app against the migrated database before production approval. Rolling images back leaves applied migrations in place. For a bad migration, stop writes, preserve logs and a snapshot, and assess a forward corrective migration first. When recovery requires restoring data, restore the pre-deploy point into a separate database, verify it with the previous image, reconcile writes made since that point, and switch traffic only after verification. Do not rewrite applied Flyway scripts or use `repair` to undo schema changes.
