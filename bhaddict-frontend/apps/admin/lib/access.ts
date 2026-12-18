export type Role = 'STAFF' | 'ADMIN'

export const sections = {
  orders: 'Orders', products: 'Products', categories: 'Categories', brands: 'Brands',
  collections: 'Collections', sizes: 'Sizes', colors: 'Colors', 'size-guides': 'Size guides',
  inventory: 'Inventory', returns: 'Returns', reviews: 'Reviews', 'shipping-rates': 'Shipping rates',
  'payment-reviews': 'Payment reviews', refunds: 'Refunds', promotions: 'Promotions',
  coupons: 'Coupons', 'exchange-rates': 'Exchange rates', users: 'Users and roles',
  notifications: 'Notifications', audit: 'Audit log', sales: 'Sales report',
} as const
export type Section = keyof typeof sections
const kmSections: Record<Section, string> = {
  orders: 'ការបញ្ជាទិញ', products: 'ទំនិញ', categories: 'ប្រភេទ', brands: 'ម៉ាក',
  collections: 'បណ្តុំសម្លៀកបំពាក់', sizes: 'ទំហំ', colors: 'ពណ៌', 'size-guides': 'តារាងទំហំ',
  inventory: 'ស្តុក', returns: 'ការត្រឡប់ទំនិញ', reviews: 'ការវាយតម្លៃ', 'shipping-rates': 'ថ្លៃដឹកជញ្ជូន',
  'payment-reviews': 'ការពិនិត្យការទូទាត់', refunds: 'ការសងប្រាក់', promotions: 'កម្មវិធីបញ្ចុះតម្លៃ',
  coupons: 'ប័ណ្ណបញ្ចុះតម្លៃ', 'exchange-rates': 'អត្រាប្តូរប្រាក់', users: 'អ្នកប្រើប្រាស់ និងតួនាទី',
  notifications: 'ការជូនដំណឹង', audit: 'កំណត់ហេតុសវនកម្ម', sales: 'របាយការណ៍លក់',
}
export function sectionLabel(section: Section, locale: string) {
  return locale === 'km' ? kmSections[section] : sections[section]
}

const restricted = new Set<Section>([
  'payment-reviews', 'refunds', 'promotions', 'coupons', 'exchange-rates', 'users', 'notifications', 'audit', 'sales',
])

export function canView(role: Role, section: Section) {
  return role === 'ADMIN' || !restricted.has(section)
}

export const staffActions = ['prepare', 'ship', 'event', 'collect', 'inspect', 'decide', 'moderate'] as const
const adminActions = [
  'adminCancel', 'reconcile', 'transition', 'updateShipment', 'resolve', 'createProduct', 'updateProduct',
  'removeProduct', 'createVariant', 'updateVariant', 'removeVariant', 'addImage', 'updateImage', 'removeImage',
  'createTerm', 'updateTerm', 'removeTerm', 'adjust', 'threshold', 'createPromotion', 'updatePromotion',
  'archivePromotion', 'createCoupon', 'updateCoupon', 'archiveCoupon', 'changeDelivery', 'changeRate',
  'approve', 'settle', 'updateProfile_1', 'changeRole', 'retry',
] as const
export const actions = [...staffActions, ...adminActions] as const
export type Action = typeof actions[number]
export function canAct(role: Role, action: Action) {
  return role === 'ADMIN' || (staffActions as readonly string[]).includes(action)
}

export const sensitive = new Set<Action>(['approve', 'settle', 'resolve', 'changeRole'])
