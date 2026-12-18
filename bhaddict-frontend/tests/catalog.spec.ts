import { expect, test } from '@playwright/test'

test('Khmer search passes the query to the API and shows the matching product', async ({ page }) => {
  await page.goto('/km/products')
  await page.getByRole('searchbox').fill('អាវយឺត')
  await page.getByRole('button', { name: 'ស្វែងរក', exact: true }).click()
  await expect(page.getByRole('link', { name: /អាវយឺតពណ៌ខ្មៅ/ })).toBeVisible()
  await expect(page.getByRole('link', { name: /ខោជើងវែង/ })).toHaveCount(0)
})

test('Khmer catalog fits a narrow mobile viewport', async ({ page }) => {
  const hydrationErrors: string[] = []
  page.on('pageerror', error => {
    if (/hydration|server rendered text/i.test(error.message)) hydrationErrors.push(error.message)
  })
  await page.setViewportSize({ width: 320, height: 740 })
  await page.goto('/km/products/black-cotton-t-shirt')
  await expect(page.locator('html')).toHaveAttribute('lang', 'km')
  await expect(page.getByRole('heading', { name: 'អាវយឺតពណ៌ខ្មៅ' })).toBeVisible()
  await page.evaluate(() => document.fonts.ready)
  expect(hydrationErrors).toEqual([])
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320)
  expect(await page.getByRole('heading', { name: 'អាវយឺតពណ៌ខ្មៅ' }).evaluate(heading =>
    heading.scrollHeight <= heading.clientHeight + 1)).toBe(true)
  await expect(page.getByRole('button', { name: 'បន្ថែមទៅកន្ត្រក' })).toBeEnabled()
})

test('store pages send browser protection headers', async ({ request }) => {
  const response = await request.get('/en')
  expect(response.ok()).toBe(true)
  expect(response.headers()['content-security-policy']).toMatch(/script-src .*'nonce-/)
  expect(response.headers()['x-frame-options']).toBe('DENY')
  expect(response.headers()['x-content-type-options']).toBe('nosniff')
})
