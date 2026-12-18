import { expect, test, type Page } from '@playwright/test'

const admin = 'http://localhost:3001/en'

async function signIn(page: Page, role: 'staff' | 'admin') {
  await page.goto(`${admin}/sign-in`)
  await page.getByLabel('Email').fill(`${role}@example.test`)
  await page.getByLabel('Password').fill('A fixture password')
  await page.getByRole('button', { name: 'Sign in', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible()
}

test('staff permissions hide admin-only actions and reject a direct visit', async ({ page }) => {
  await signIn(page, 'staff')
  await expect(page.getByRole('heading', { name: 'Orders to ship' })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Payments to review', exact: true })).toHaveCount(0)
  await page.getByRole('link', { name: 'Orders', exact: true }).click()
  await page.getByRole('link', { name: 'BH-TEST-1' }).click()
  await expect(page.getByRole('button', { name: 'Ship', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Cancel', exact: true })).toHaveCount(0)
  const response = await page.goto(`${admin}/payment-reviews`)
  expect(response?.status()).toBe(404)
})

test('admin sees payments to review and can open the cancellation confirmation', async ({ page }) => {
  await signIn(page, 'admin')
  await expect(page.getByRole('heading', { name: 'Payments to review' })).toBeVisible()
  await page.getByRole('link', { name: 'Orders', exact: true }).click()
  await page.getByRole('link', { name: 'BH-TEST-1' }).click()
  await expect(page.getByText('Confirm this action', { exact: true })).toBeVisible()
})
