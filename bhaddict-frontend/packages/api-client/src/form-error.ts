import type { FormProblem } from './index.ts'

const messages: Record<string, [string, string]> = {
  INVALID_PHONE: ['Enter a valid Cambodian mobile number.', 'សូមបញ្ចូលលេខទូរស័ព្ទកម្ពុជាដែលត្រឹមត្រូវ។'],
  INVALID_CHALLENGE: ['The code is wrong or expired. Check it or request a new code.', 'លេខកូដមិនត្រឹមត្រូវ ឬផុតកំណត់។ សូមពិនិត្យ ឬស្នើលេខកូដថ្មី។'],
  RATE_LIMITED: ['Too many attempts. Wait a few minutes and try again.', 'អ្នកបានព្យាយាមច្រើនដងពេក។ សូមរង់ចាំពីរបីនាទី រួចព្យាយាមម្តងទៀត។'],
  SMS_UNAVAILABLE: ['The text message service is unavailable. Try again later.', 'សេវាផ្ញើសារមិនអាចប្រើបានទេ។ សូមព្យាយាមម្តងទៀតពេលក្រោយ។'],
  EMPTY_CART: ['Your cart is unavailable. Open your cart and add an item again.', 'កន្ត្រកមិនអាចប្រើបានទេ។ សូមបើកកន្ត្រក ហើយបន្ថែមទំនិញម្តងទៀត។'],
  INVALID_CART: ['Your cart has changed. Open it and check the items.', 'កន្ត្រករបស់អ្នកបានផ្លាស់ប្តូរ។ សូមបើកកន្ត្រក ហើយពិនិត្យទំនិញ។'],
  CART_NOT_FOUND: ['This cart has expired. Open the shop and add your items again.', 'កន្ត្រកនេះផុតកំណត់ហើយ។ សូមបើកហាង ហើយបន្ថែមទំនិញម្តងទៀត។'],
  CATALOG_ITEM_UNAVAILABLE: ['This size or color is unavailable. Choose another option.', 'ទំហំ ឬពណ៌នេះមិនអាចទិញបានទេ។ សូមជ្រើសជម្រើសផ្សេង។'],
  INVALID_LOCATION_HIERARCHY: ['Choose a province, district, and commune that belong together.', 'សូមជ្រើសរើសខេត្ត ស្រុក និងឃុំឱ្យត្រូវគ្នា។'],
  COUPON_UNAVAILABLE: ['This coupon can’t be used for this order.', 'ប័ណ្ណបញ្ចុះតម្លៃនេះមិនអាចប្រើសម្រាប់ការបញ្ជាទិញនេះបានទេ។'],
  INSUFFICIENT_STOCK: ['There isn’t enough stock. Reduce the quantity or choose another item.', 'ស្តុកមិនគ្រប់ទេ។ សូមបន្ថយចំនួន ឬជ្រើសទំនិញផ្សេង។'],
  VARIANT_UNAVAILABLE: ['This size or color is no longer available.', 'ទំហំ ឬពណ៌នេះលែងមានទៀតហើយ។'],
  PHONE_PROOF_REQUIRED: ['Verify your phone before placing the order.', 'សូមផ្ទៀងផ្ទាត់លេខទូរស័ព្ទមុនពេលបញ្ជាទិញ។'],
  PHONE_SCOPE_REQUIRED: ['Open your cart or sign in before asking for a code.', 'សូមបើកកន្ត្រក ឬចូលគណនីមុនស្នើលេខកូដ។'],
  INVALID_CREDENTIALS: ['The email or password is incorrect.', 'អ៊ីមែល ឬពាក្យសម្ងាត់មិនត្រឹមត្រូវ។'],
  IDEMPOTENCY_CONFLICT: ['This order changed while it was being submitted. Check your order history before trying again.', 'ការបញ្ជាទិញបានផ្លាស់ប្តូរពេលកំពុងដាក់ស្នើ។ សូមពិនិត្យប្រវត្តិបញ្ជាទិញមុនព្យាយាមម្តងទៀត។'],
  INVALID_IMAGE: ['Choose a supported image file.', 'សូមជ្រើសឯកសាររូបភាពដែលគាំទ្រ។'],
  INVALID_IMAGE_ALT: ['Enter an image description in both languages.', 'សូមបញ្ចូលការពិពណ៌នារូបភាពជាភាសាទាំងពីរ។'],
  IMAGE_STORAGE_UNAVAILABLE: ['Images can’t be uploaded right now. Try again later.', 'មិនអាចបង្ហោះរូបភាពនៅពេលនេះទេ។ សូមព្យាយាមម្តងទៀតពេលក្រោយ។'],
  ADDRESS_REQUIRED: ['Enter or select a delivery address.', 'សូមបញ្ចូល ឬជ្រើសរើសអាសយដ្ឋានដឹកជញ្ជូន។'],
  GUEST_CART_REQUIRED: ['Open your cart and add an item before checking out.', 'សូមបើកកន្ត្រក ហើយបន្ថែមទំនិញមុនពេលទូទាត់។'],
  QUANTITY_LIMIT: ['The quantity is above the allowed limit.', 'ចំនួនទំនិញលើសកម្រិតដែលអនុញ្ញាត។'],
  TRACKING_IN_USE: ['That tracking number is already in use for this carrier.', 'លេខតាមដាននេះត្រូវបានប្រើរួចហើយសម្រាប់ក្រុមហ៊ុនដឹកជញ្ជូននេះ។'],
  SHIPMENT_CONFLICT: ['The current delivery or payment status prevents this action.', 'ស្ថានភាពដឹកជញ្ជូន ឬទូទាត់បច្ចុប្បន្នមិនអនុញ្ញាតសកម្មភាពនេះទេ។'],
  RETURN_CONFLICT: ['This item can’t be returned or exchanged in its current state.', 'មិនអាចត្រឡប់ ឬប្តូរទំនិញនេះក្នុងស្ថានភាពបច្ចុប្បន្នទេ។'],
  REFUND_CONFLICT: ['Check the refundable amount and whether the return was approved.', 'សូមពិនិត្យចំនួនប្រាក់ដែលអាចសងវិញ និងការអនុម័តការត្រឡប់ទំនិញ។'],
  INVALID_PROMOTION: ['Check the discount amount and promotion dates.', 'សូមពិនិត្យចំនួនបញ្ចុះតម្លៃ និងកាលបរិច្ឆេទកម្មវិធី។'],
  COUPON_CODE_IN_USE: ['That coupon code already exists.', 'លេខកូដប័ណ្ណបញ្ចុះតម្លៃនេះមានរួចហើយ។'],
  INVOICE_UNAVAILABLE: ['The invoice hasn’t been issued yet.', 'វិក្កយបត្រមិនទាន់ត្រូវបានចេញទេ។'],
  KHQR_UNAVAILABLE: ['KHQR is unavailable right now. Try again later.', 'មិនអាចប្រើ KHQR នៅពេលនេះទេ។ សូមព្យាយាមម្តងទៀតពេលក្រោយ។'],
  BAKONG_BUDGET_EXHAUSTED: ['Payment checks have reached their daily limit. Try again later.', 'ការពិនិត្យការទូទាត់បានដល់កម្រិតប្រចាំថ្ងៃ។ សូមព្យាយាមម្តងទៀតពេលក្រោយ។'],
  PAYMENT_NOT_RENEWABLE: ['This payment is no longer eligible for a new QR code.', 'ការទូទាត់នេះមិនអាចស្នើលេខកូដ QR ថ្មីបានទៀតទេ។'],
  PAYMENT_CHECK_UNAVAILABLE: ['We couldn’t check the payment. Try again later.', 'មិនអាចពិនិត្យការទូទាត់បានទេ។ សូមព្យាយាមម្តងទៀតពេលក្រោយ។'],
  NOTIFICATION_RETRY_CONFLICT: ['Only failed notifications can be sent again.', 'អាចផ្ញើម្តងទៀតបានតែការជូនដំណឹងដែលផ្ញើមិនបាន។'],
  UNAUTHORIZED: ['Please sign in again.', 'សូមចូលគណនីម្តងទៀត។'],
  FORBIDDEN: ['You don’t have permission to do this.', 'អ្នកមិនមានសិទ្ធិធ្វើសកម្មភាពនេះទេ។'],
  NOT_FOUND: ['This item could not be found.', 'រកមិនឃើញទិន្នន័យនេះទេ។'],
  CONFLICT: ['This action no longer matches the current state. Refresh and try again.', 'សកម្មភាពនេះមិនត្រូវនឹងស្ថានភាពបច្ចុប្បន្នទេ។ សូមផ្ទុកទំព័រឡើងវិញ ហើយព្យាយាមម្តងទៀត។'],
  INVALID_REQUEST: ['Some details are missing or invalid. Check the form and try again.', 'ព័ត៌មានខ្លះបាត់ ឬមិនត្រឹមត្រូវ។ សូមពិនិត្យទម្រង់ ហើយព្យាយាមម្តងទៀត។'],
  SERVICE_UNAVAILABLE: ['The service is unavailable right now. Please try again.', 'សេវាមិនអាចប្រើបាននៅពេលនេះទេ។ សូមព្យាយាមម្តងទៀត។'],
}

export function formError(problem: FormProblem, locale: string) {
  const { status, code, fields } = problem
  const key = fields?.some(field => /(^|\.)(phone|recipientPhone)$/.test(field)) ? 'INVALID_PHONE'
    : code && Object.hasOwn(messages, code) ? code
      : status === 429 ? 'RATE_LIMITED' : status === 401 ? 'UNAUTHORIZED' : status === 403 ? 'FORBIDDEN'
        : status === 404 ? 'NOT_FOUND' : status === 409 ? 'CONFLICT' : status >= 500 ? 'SERVICE_UNAVAILABLE' : 'INVALID_REQUEST'
  return messages[key][locale === 'km' ? 1 : 0]
}
