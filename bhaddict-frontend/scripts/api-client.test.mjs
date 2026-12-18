import assert from 'node:assert/strict'
import { test } from 'node:test'
import { ApiError, createApiClient } from '../packages/api-client/src/index.ts'

const baseUrl = process.env.BHADDICT_API_ORIGIN ?? 'http://localhost:8080'
const client = createApiClient({ baseUrl })

test('live catalog pagination, English and Khmer search, and product detail', async () => {
  const first = await client.request('browse', { query: { page: 0, sizePerPage: 1, sort: 'newest' } })
  assert.equal(first.status, 200)
  assert.equal(first.data.items.length, 1)
  const [product] = first.data.items
  const second = await client.request('browse', { query: { page: 1, sizePerPage: 1, sort: 'newest' } })
  assert.equal(second.data.items.length, 1)
  assert.notEqual(second.data.items[0].id, product.id)
  for (const name of [product.nameEn, product.nameKm]) {
    const matches = await client.request('browse', { query: { q: name } })
    assert.ok(matches.data.items.some(item => item.id === product.id))
  }
  const detail = await client.request('product', { path: { slug: product.slug } })
  assert.equal(detail.data.id, product.id)
  assert.equal(typeof product.minPriceKhr, 'number')
  assert.ok(detail.data.variants.length > 0)
  assert.ok(detail.data.variants.every(variant => typeof variant.priceKhr === 'number'))
})

test('live public collections and delivery locations', async () => {
  const collections = await client.request('terms', { path: { kind: 'collections' } })
  assert.ok(Array.isArray(collections.data))
  const locations = await client.request('locations', {})
  assert.ok(Array.isArray(locations.data))
})

test('live admin budget rejects anonymous access', async () => {
  await assert.rejects(client.request('bakongBudget', {}), error =>
    error instanceof ApiError && [401, 403].includes(error.status))
})

test('guest rotation headers are available and order creation sends idempotency key', async () => {
  const id = '10000000-0000-4000-8000-000000000000'
  const calls = []
  const mock = createApiClient({
    baseUrl,
    fetcher: async (url, options) => {
      calls.push({ url, options })
      if (options.method === 'POST') return Response.json({}, { status: 201 })
      return Response.json({}, { headers: { 'X-Guest-Order': 'rotated-placeholder' } })
    },
  })
  const address = await mock.request('deliveryAddress', { path: { id }, header: { 'X-Guest-Order': 'first-placeholder' } })
  const latest = address.headers.get('X-Guest-Order')
  assert.equal(latest, 'rotated-placeholder')
  await mock.request('invoice', { path: { id }, header: { 'X-Guest-Order': latest } })
  await mock.request('place', {
    header: { 'Idempotency-Key': id },
    body: { quote: { currency: 'USD' }, paymentMethod: 'COD' },
  })
  assert.equal(calls[1].options.headers.get('X-Guest-Order'), latest)
  assert.equal(calls[2].options.headers.get('Idempotency-Key'), id)
  assert.equal(JSON.parse(calls[2].options.body).paymentMethod, 'COD')
})
