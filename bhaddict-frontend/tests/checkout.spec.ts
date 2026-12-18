import { expect, test, type Page } from '@playwright/test'

export async function checkout(page: Page, method: 'COD' | 'KHQR') {
  await page.goto('/en/products/black-cotton-t-shirt')
  await page.getByRole('button', { name: 'Add to cart' }).click()
  await expect(page.getByText('Added to cart.')).toBeVisible()
  await page.getByRole('link', { name: 'Cart', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'TEST-TEE' })).toBeVisible()
  await page.getByRole('link', { name: 'Checkout', exact: true }).click()
  await page.getByLabel('Recipient name').fill('Fixture Customer')
  await page.getByLabel('Phone', { exact: true }).fill('012345678')
  await page.getByRole('button', { name: 'Send code' }).click()
  await page.getByLabel('Verification code').fill('123456')
  await page.getByRole('button', { name: 'Verify', exact: true }).click()
  await expect(page.getByText('Phone verified')).toBeVisible()
  await page.getByLabel('Province').selectOption({ label: 'Phnom Penh' })
  await page.getByLabel('District').selectOption({ label: 'Daun Penh' })
  await page.getByLabel('Commune').selectOption({ label: 'Wat Phnom' })
  await page.getByLabel('Street address').fill('Test delivery address')
  await page.getByLabel('Payment method').selectOption(method)
  await page.getByRole('button', { name: 'Get totals' }).click()
  await expect(page.getByText('Payable')).toBeVisible()
  await page.getByRole('button', { name: 'Place order' }).click()
  const suffix = method === 'KHQR' ? '/payment' : ''
  await expect(page).toHaveURL(new RegExp(`/en/orders/[^/]+${suffix}$`))
}

test('browsing through checkout places a verified COD order', async ({ page }) => {
  await checkout(page, 'COD')
  await expect(page.getByRole('heading', { name: 'BH-TEST-1' })).toBeVisible()
})

test('adding a product replaces an expired guest cart', async ({ page, context }) => {
  await page.route('**/fixture-expired-cart', route => route.fulfill({
    status: 200, body: '',
    headers: { 'set-cookie': '__Host-bh-store-cart=fixture-expired-cart; Path=/; Secure; HttpOnly; SameSite=Lax' },
  }))
  await page.goto('/fixture-expired-cart')
  expect(await context.cookies()).toEqual(expect.arrayContaining([
    expect.objectContaining({ name: '__Host-bh-store-cart', value: 'fixture-expired-cart', httpOnly: true, secure: true }),
  ]))
  await page.goto('/en/products/black-cotton-t-shirt')
  await page.getByRole('button', { name: 'Add to cart' }).click()
  await expect(page.getByText('Added to cart.')).toBeVisible()
  expect((await context.cookies()).find(cookie => cookie.name === '__Host-bh-store-cart')?.value).toBe('mock-cart-cookie')
  await page.getByRole('link', { name: 'Cart', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'TEST-TEE' })).toBeVisible()
})

test('KHQR renders the payment and polls the storefront for paid status', async ({ page }) => {
  let checks = 0
  let qrSeen = false
  await page.route('**/api/orders/*/payment', route => route.fulfill({ json: {
    method: 'KHQR', state: ++checks > 1 && qrSeen ? 'PAID' : 'PENDING', amount: 16, currency: 'USD',
    qr: 'fixture QR payload', expiresAt: new Date(Date.now() + 60_000).toISOString(),
  } }))
  await checkout(page, 'KHQR')
  await expect(page.getByRole('img', { name: 'Scan Bakong KHQR' })).toBeVisible()
  qrSeen = true
  await expect(page.getByText('Paid', { exact: true })).toBeVisible({ timeout: 12000 })
  expect(checks).toBeGreaterThanOrEqual(2)
})

test('an expired KHQR can be renewed for the same guest order', async ({ page }) => {
  await page.route('**/api/orders/*/payment', route => route.fulfill({ json: {
    method: 'KHQR', state: 'EXPIRED', amount: 16, currency: 'USD',
  } }))
  await checkout(page, 'KHQR')
  const orderUrl = page.url()
  await page.getByRole('button', { name: 'Get new QR' }).click()
  await expect(page.getByText('Paid', { exact: true })).toBeVisible()
  expect(page.url()).toBe(orderUrl)
})

test('guest invoice uses the replacement credential from the address response', async ({ page, context }) => {
  await checkout(page, 'COD')
  await page.getByRole('button', { name: 'Delivery address', exact: true }).click()
  await expect(page.getByText(/Fixture Customer/)).toBeVisible()
  await page.getByRole('button', { name: 'Invoice', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Invoice INV-TEST-1' })).toBeVisible()
  const cookie = (await context.cookies()).find(entry => entry.name.startsWith('__Host-bh-order-'))
  expect(cookie).toMatchObject({ httpOnly: true, secure: true, sameSite: 'Lax' })
  expect(await page.evaluate(() => document.cookie)).not.toContain('mock-rotated-order-cookie')
})
