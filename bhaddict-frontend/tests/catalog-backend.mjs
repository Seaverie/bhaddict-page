import { createServer } from 'node:http'
import { randomUUID } from 'node:crypto'

const ids = {
  product: 'b0020000-0000-4000-8000-000000000001',
  size: 'b0040000-0000-4000-8000-000000000001',
  color: 'b0050000-0000-4000-8000-000000000001',
  variant: 'b0060000-0000-4000-8000-000000000001',
}
const products = [
  { id: ids.product, slug: 'black-cotton-t-shirt', nameEn: 'Black cotton T-shirt', nameKm: 'អាវយឺតពណ៌ខ្មៅ', minPriceUsd: 14, minPriceKhr: 57400 },
  { id: 'b0020000-0000-4000-8000-000000000002', slug: 'straight-leg-trousers', nameEn: 'Straight-leg trousers', nameKm: 'ខោជើងវែង', minPriceUsd: 22 },
]
const detail = {
  ...products[0], descriptionEn: 'Cotton jersey.', descriptionKm: 'ក្រណាត់កប្បាស។',
  categoryIds: [], collectionIds: [], active: true, createdAt: '2026-01-01T00:00:00Z',
  variants: [{ id: ids.variant, sizeId: ids.size, colorId: ids.color, sku: 'TEST-TEE', priceUsd: 14, priceKhr: 57400, active: true, availableStock: 3 }],
  images: [],
}
const term = (id, kind, nameEn, nameKm) => ({ id, kind, nameEn, nameKm, slug: nameEn.toLowerCase(), active: true })
const pageData = (items, page = 0, pageSize = 20) =>
  ({ items: items.slice(page * pageSize, (page + 1) * pageSize), page, pageSize, total: items.length })
const orderId = 'b0070000-0000-4000-8000-000000000001'
const province = { id: 'b0080000-0000-4000-8000-000000000001', level: 'PROVINCE', code: '12', nameEn: 'Phnom Penh', nameKm: 'ភ្នំពេញ' }
const district = { ...province, id: 'b0080000-0000-4000-8000-000000000002', level: 'DISTRICT', parentId: province.id, nameEn: 'Daun Penh' }
const commune = { ...province, id: 'b0080000-0000-4000-8000-000000000003', level: 'COMMUNE', parentId: district.id, nameEn: 'Wat Phnom' }
const totals = { currency: 'USD', khrPerUsd: 4100, subtotalUsd: 14, discountUsd: 0, deliveryUsd: 2, totalUsd: 16, payable: 16, roundingAdjustment: 0 }
const order = { id: orderId, number: 'BH-TEST-1', status: 'CONFIRMED', paymentMethod: 'COD', paymentState: 'COD_DUE',
  createdAt: '2026-01-01T00:00:00Z', totals, items: [], history: [], cancellationRequested: false, invoiceNumber: 'INV-TEST-1' }
const delivery = { province, district, commune, recipientName: 'Fixture Customer', recipientPhone: '012345678', addressLine: 'Test delivery address' }
const mockCart = { guestCartToken: 'mock-cart-cookie', items: [
  { variantId: ids.variant, sku: 'TEST-TEE', productId: ids.product, quantity: 1, priceUsd: 14, available: true },
] }
const sessions = new Map()

createServer(async (request, response) => {
  const url = new URL(request.url, 'http://localhost:8089')
  const path = url.pathname.replace(/^\/api\/v1/, '')
  const send = (data, status = 200, headers = {}) => {
    response.writeHead(status, { 'Content-Type': 'application/json', ...headers })
    response.end(JSON.stringify(data))
  }
  const body = async () => {
    let raw = ''
    for await (const chunk of request) raw += chunk
    return raw ? JSON.parse(raw) : null
  }
  const profile = sessions.get(request.headers.authorization?.replace(/^Bearer /, ''))
  if (path === '/auth/login') {
    const credentials = await body()
    const role = credentials.email.startsWith('admin@') ? 'ADMIN' : credentials.email.startsWith('staff@') ? 'STAFF' : 'CUSTOMER'
    const accessToken = randomUUID()
    sessions.set(accessToken, { id: orderId, email: credentials.email, role, language: 'en' })
    return send({ accessToken, refreshToken: randomUUID(), expiresIn: 900, cartMergeIssues: [] })
  }
  if (path === '/me') return profile ? send(profile) : send({}, 401)
  if (path === '/admin/orders/status-counts') return profile ? send({ total: 1, counts: { PREPARING: 1 } }) : send({}, 401)
  if (path === '/admin/orders') return profile ? send(pageData([{ ...order, status: 'PREPARING' }])) : send({}, 401)
  if (path === `/admin/orders/${orderId}`) return profile ? send({ ...order, status: 'PREPARING' }) : send({}, 401)
  if (path === '/admin/inventory') return profile ? send([]) : send({}, 401)
  if (path === '/admin/bakong-budget') return profile?.role === 'ADMIN' ? send({ requestsToday: 0, budgetRemaining: 100, dailyBudget: 100 }) : send({}, 403)
  if (path === '/admin/reports/sales' || path === '/admin/payment-reviews') return profile?.role === 'ADMIN' ? send([]) : send({}, 403)
  if (path === '/products') {
    const q = url.searchParams.get('q')?.normalize('NFC').toLowerCase() ?? ''
    return send(pageData(products.filter(item => [item.nameEn, item.nameKm].some(name => name.toLowerCase().includes(q))),
      Number(url.searchParams.get('page') ?? 0), Number(url.searchParams.get('sizePerPage') ?? 20)))
  }
  if (path === `/products/${detail.slug}`) return send(detail)
  if (path === `/products/${ids.product}/reviews`) return send(pageData([]))
  if (path === '/sizes') return send([term(ids.size, 'sizes', 'Medium', 'មធ្យម')])
  if (path === '/colors') return send([term(ids.color, 'colors', 'Black', 'ខ្មៅ')])
  if (path === '/collections' || path === '/categories') return send([])
  if (path === '/locations') {
    const parent = url.searchParams.get('parentId')
    return send(parent === province.id ? [district] : parent === district.id ? [commune] : [province])
  }
  if (path === `/cart/items/${ids.variant}` && request.method === 'PUT') {
    return request.headers['x-guest-cart'] === 'fixture-expired-cart'
      ? send({ code: 'CART_NOT_FOUND', message: 'The cart was not found.' }, 404) : send(mockCart)
  }
  if (path === '/cart') return request.headers['x-guest-cart'] === 'fixture-expired-cart'
    ? send({ code: 'CART_NOT_FOUND', message: 'The cart was not found.' }, 404) : send(mockCart)
  if (path === '/auth/otp/request') return (await body())?.guestSession === mockCart.guestCartToken
    ? send({ challengeId: orderId }, 202) : send({}, 400)
  if (path === '/auth/otp/verify') return (await body())?.guestSession === mockCart.guestCartToken
    ? send({ phone: '012345678', checkoutProof: 'mock-phone-proof' }) : send({}, 400)
  if (path === '/checkout/quote') return send(totals)
  if (path === '/orders' && request.method === 'POST') {
    const data = await body()
    if (!request.headers['idempotency-key'] || !data.phoneProof) return send({}, 400)
    return send({ order: { ...order, paymentMethod: data.paymentMethod }, guestOrderToken: 'mock-order-cookie' }, 201)
  }
  if (path === `/orders/${orderId}`) return send(order)
  if (path === `/orders/${orderId}/address`) {
    if (request.headers['x-guest-order'] !== 'mock-order-cookie') return send({}, 401)
    return send(delivery, 200, { 'X-Guest-Order': 'mock-rotated-order-cookie' })
  }
  if (path === `/orders/${orderId}/invoice`) {
    if (request.headers['x-guest-order'] !== 'mock-rotated-order-cookie') return send({}, 401)
    return send({ invoiceNumber: order.invoiceNumber, issuedAt: order.createdAt, orderNumber: order.number,
      storeName: 'Bhaddict', totals, recipient: delivery, items: [] })
  }
  if (path === `/orders/${orderId}/payment/renew` && request.method === 'POST') {
    if (request.headers['x-guest-order'] !== 'mock-order-cookie') return send({}, 401)
    return send({ method: 'KHQR', state: 'PAID', amount: 16, currency: 'USD' })
  }
  return send({}, 404)
}).listen(8089)
