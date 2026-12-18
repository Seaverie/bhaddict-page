import { expect, test } from '@playwright/test'

test('real backend serves the seeded catalog and both web apps start', async ({ page, request }) => {
  const api = await request.get('http://localhost:8080/api/v1/products/black-cotton-t-shirt')
  expect(api.status()).toBe(200)
  expect((await api.json()).slug).toBe('black-cotton-t-shirt')
  expect((await page.goto('/en'))?.status()).toBe(200)
  expect((await page.goto('/en/products/black-cotton-t-shirt'))?.status()).toBe(200)
  expect((await page.goto('http://localhost:3001/en/sign-in'))?.status()).toBe(200)
})
