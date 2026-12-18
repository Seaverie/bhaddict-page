# Tests to run locally

From the repository root, install Node.js 24 or later and run:

```powershell
npm ci
npx playwright install chromium
npm run test:e2e
```

The command starts the two Next.js apps on ports 3000 and 3001 and a fixture API on port 8089. Keep those ports free. The fixture supplies OTP, order, payment and staff responses, so the browser suite uses no live Bakong calls.

| Playwright test | Exact command |
| --- | --- |
| Khmer search passes the query to the API and shows the matching product | `npm run test:e2e -- tests/catalog.spec.ts -g "Khmer search passes the query to the API and shows the matching product"` |
| Khmer catalog fits a narrow mobile viewport | `npm run test:e2e -- tests/catalog.spec.ts -g "Khmer catalog fits a narrow mobile viewport"` |
| Store pages send browser protection headers | `npm run test:e2e -- tests/catalog.spec.ts -g "store pages send browser protection headers"` |
| Browsing through checkout places a verified COD order | `npm run test:e2e -- tests/checkout.spec.ts -g "browsing through checkout places a verified COD order"` |
| Adding a product replaces an expired guest cart | `npm run test:e2e -- tests/checkout.spec.ts -g "adding a product replaces an expired guest cart"` |
| KHQR renders the payment and polls the storefront for paid status | `npm run test:e2e -- tests/checkout.spec.ts -g "KHQR renders the payment and polls the storefront for paid status"` |
| An expired KHQR can be renewed for the same guest order | `npm run test:e2e -- tests/checkout.spec.ts -g "an expired KHQR can be renewed for the same guest order"` |
| Guest invoice uses the replacement credential from the address response | `npm run test:e2e -- tests/checkout.spec.ts -g "guest invoice uses the replacement credential from the address response"` |
| Staff permissions hide admin-only actions and reject a direct visit | `npm run test:e2e -- tests/admin.spec.ts -g "staff permissions hide admin-only actions and reject a direct visit"` |
| Admin sees payments to review and can open the cancellation confirmation | `npm run test:e2e -- tests/admin.spec.ts -g "admin sees payments to review and can open the cancellation confirmation"` |

Run `npm test` for the Vitest stage gate. Run `npm run api:test` with the Spring Boot backend running on port 8080 for live API checks.

Run `npm run test:dev-security` to check both real Next.js dev servers for credential logging, origin checks, and favicon and locale routing. It uses synthetic credentials and ports 3310 and 3311.
