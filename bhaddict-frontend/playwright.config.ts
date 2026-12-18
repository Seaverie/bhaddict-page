import { defineConfig, devices } from '@playwright/test'

const realBackend = process.env.BHADDICT_E2E_REAL === '1'
const apiOrigin = realBackend ? 'http://localhost:8080' : 'http://localhost:8089'

export default defineConfig({
  testDir: './tests',
  testMatch: realBackend ? '**/real-backend.spec.ts' : '**/*.spec.ts',
  testIgnore: realBackend ? [] : '**/real-backend.spec.ts',
  use: { baseURL: 'http://localhost:3000' },
  projects: [{ name: 'mobile', use: { ...devices['Pixel 7'] } }],
  webServer: [
    ...(realBackend ? [{
      command: 'java -jar ../build/libs/bhaddict-0.1.0.jar --spring.profiles.active=dev --bhaddict.payments.jobs-enabled=false --management.health.mail.enabled=false',
      url: `${apiOrigin}/actuator/health`,
      env: {
        AUTH_SECRET: Buffer.from(crypto.getRandomValues(new Uint8Array(32))).toString('base64'),
        SQLITE_PATH: 'build-e2e.sqlite',
      },
      timeout: 120_000,
    }] : [{ command: 'node tests/catalog-backend.mjs', port: 8089 }]),
    {
      command: 'npm run dev:storefront',
      url: 'http://localhost:3000/en',
      env: { BHADDICT_API_ORIGIN: apiOrigin },
      timeout: 120_000,
    },
    {
      command: 'npm run dev:admin',
      url: 'http://localhost:3001/en/sign-in',
      env: { BHADDICT_API_ORIGIN: apiOrigin },
      timeout: 120_000,
    },
  ],
})
