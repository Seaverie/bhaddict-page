// Generated from openapi/bhaddict.json by scripts/generate-api.mjs.
export interface Schemas {
  "DeliveryRateInput": { "amountUsd": number }
  "DeliveryRateResponse": { "zone": "PHNOM_PENH" | "PROVINCES"; "amountUsd": number }
  "CartQuantity": { "quantity": number }
  "CartLine": { "variantId": string; "sku": string; "productId": string; "quantity": number; "priceUsd": number; "available": boolean }
  "CartResponse": { "guestCartToken"?: string | null; "items": Array<Schemas["CartLine"]> }
  "TermInput": { "slug": string; "nameEn": string; "nameKm": string; "detailsEn"?: string | null; "detailsKm"?: string | null; "active"?: boolean }
  "TermResponse": { "id": string; "kind": "CATEGORY" | "BRAND" | "COLLECTION" | "SIZE" | "COLOR" | "SIZE_GUIDE"; "slug": string; "nameEn": string; "nameKm": string; "detailsEn"?: string | null; "detailsKm"?: string | null; "active": boolean }
  "RoleChange": { "role": "CUSTOMER" | "STAFF" | "ADMIN" }
  "AccountResponse": { "id": string; "email": string; "role": "CUSTOMER" | "STAFF" | "ADMIN" }
  "PromotionInput": { "name": string; "kind": "FIXED" | "PERCENT"; "amount": number; "minimumUsd": number; "startsAt": string; "endsAt": string; "active"?: boolean }
  "PromotionResponse": { "id": string; "name": string; "kind": "FIXED" | "PERCENT"; "amount": number; "minimumUsd": number; "startsAt": string; "endsAt": string; "active": boolean }
  "ProductInput": { "slug": string; "nameEn": string; "nameKm": string; "descriptionEn": string; "descriptionKm": string; "brandId"?: string | null; "sizeGuideId"?: string | null; "categoryIds"?: Array<string>; "collectionIds"?: Array<string>; "active"?: boolean }
  "ImageResponse": { "id": string; "url": string; "altEn": string; "altKm": string }
  "ProductResponse": { "id": string; "slug": string; "nameEn": string; "nameKm": string; "descriptionEn": string; "descriptionKm": string; "brandId"?: string | null; "sizeGuideId"?: string | null; "categoryIds": Array<string>; "collectionIds": Array<string>; "active": boolean; "createdAt": string; "variants": Array<Schemas["VariantResponse"]>; "images": Array<Schemas["ImageResponse"]> }
  "VariantResponse": { "id": string; "sizeId": string; "colorId": string; "sku": string; "priceUsd": number; "active": boolean; "availableStock": number; "priceKhr": number }
  "VariantInput": { "sizeId": string; "colorId": string; "sku": string; "priceUsd": number; "active"?: boolean }
  "CouponInput": { "promotionId": string; "code": string; "totalLimit"?: number | null; "shopperLimit"?: number | null; "active"?: boolean }
  "CouponResponse": { "id": string; "promotionId": string; "code": string; "totalLimit"?: number | null; "shopperLimit"?: number | null; "active": boolean }
  "AddressRequest": { "provinceId": string; "districtId": string; "communeId": string; "recipientName": string; "recipientPhone": string; "addressLine": string }
  "PlaceOrderRequest": { "quote": Schemas["QuoteRequest"]; "paymentMethod": "KHQR" | "COD"; "phoneProof"?: string | null }
  "QuoteRequest": { "currency": "USD" | "KHR"; "addressId"?: string | null; "address"?: Schemas["AddressRequest"] | null; "coupon"?: string | null }
  "LocationResponse": { "id": string; "parentId"?: string | null; "level": "PROVINCE" | "DISTRICT" | "COMMUNE"; "code": string; "nameEn": string; "nameKm": string }
  "OrderCreated": { "order": Schemas["OrderResponse"]; "guestOrderToken"?: string | null }
  "OrderEvent": { "status": "AWAITING_PAYMENT" | "CONFIRMED" | "PREPARING" | "SHIPPED" | "OUT_FOR_DELIVERY" | "DELIVERED" | "DELIVERY_FAILED" | "RETURN_TO_SENDER" | "CANCELLED" | "EXPIRED" | "REVIEW_REQUIRED" | "REJECTED"; "reason"?: string | null; "createdAt": string }
  "OrderLine": { "id": string; "variantId": string; "sku": string; "nameEn": string; "nameKm": string; "quantity": number; "unitUsd": number; "totalUsd": number }
  "OrderResponse": { "id": string; "number": string; "status": "AWAITING_PAYMENT" | "CONFIRMED" | "PREPARING" | "SHIPPED" | "OUT_FOR_DELIVERY" | "DELIVERED" | "DELIVERY_FAILED" | "RETURN_TO_SENDER" | "CANCELLED" | "EXPIRED" | "REVIEW_REQUIRED" | "REJECTED"; "paymentMethod": "KHQR" | "COD"; "paymentState": "PENDING" | "FINAL_CHECK" | "COD_DUE" | "COD_UNCOLLECTED" | "PAID" | "EXPIRED" | "CANCELLED" | "REVIEW_REQUIRED" | "REJECTED" | "REFUND_PENDING" | "PARTIALLY_REFUNDED" | "REFUNDED"; "createdAt": string; "paymentExpiresAt"?: string | null; "shippingAddress"?: Schemas["ShippingAddress"] | null; "totals": Schemas["OrderTotals"]; "items": Array<Schemas["OrderLine"]>; "history": Array<Schemas["OrderEvent"]>; "invoiceNumber"?: string | null; "invoiceIssuedAt"?: string | null; "cancellationRequested": boolean }
  "OrderTotals": { "currency": "USD" | "KHR"; "khrPerUsd": number; "subtotalUsd": number; "discountUsd": number; "deliveryUsd": number; "totalUsd": number; "payable": number; "roundingAdjustment": number; "phoneVerified": boolean }
  "ShippingAddress": { "province": Schemas["LocationResponse"]; "district": Schemas["LocationResponse"]; "commune": Schemas["LocationResponse"]; "recipientName": string; "recipientPhone": string; "addressLine": string }
  "ReturnInput": { "orderItemId": string; "quantity": number; "replacementVariantId"?: string | null; "reason": string }
  "ReturnView": { "id": string; "orderId": string; "orderItemId": string; "quantity": number; "replacementVariantId"?: string | null; "status": "REQUESTED" | "APPROVED" | "REJECTED" | "INSPECTED" | "EXCHANGE_READY" | "COMPLETED"; "reason": string; "staffNote"?: string | null; "trackingNumber"?: string | null; "createdAt": string }
  "PaymentView": { "method": "KHQR" | "COD"; "state": "PENDING" | "FINAL_CHECK" | "COD_DUE" | "COD_UNCOLLECTED" | "PAID" | "EXPIRED" | "CANCELLED" | "REVIEW_REQUIRED" | "REJECTED" | "REFUND_PENDING" | "PARTIALLY_REFUNDED" | "REFUNDED"; "amount": number; "currency": "USD" | "KHR"; "qr"?: string | null; "expiresAt"?: string | null }
  "ReviewInput": { "rating": number; "body": string }
  "ReviewModerationView": { "review": Schemas["ReviewView"]; "state": "PENDING" | "PUBLISHED" | "REJECTED" | "REMOVED"; "moderationNote"?: string | null }
  "ReviewView": { "id": string; "productId": string; "rating": number; "body": string; "verifiedBuyer": boolean; "createdAt": string }
  "GuestOrderRecovery": { "guestSession": string; "phoneProof": string }
  "RecoveredGuestOrder": { "guestOrderToken": string }
  "OrderAction": { "reason": string }
  "AddressResponse": { "id": string; "province": Schemas["LocationResponse"]; "district": Schemas["LocationResponse"]; "commune": Schemas["LocationResponse"]; "recipientName": string; "recipientPhone": string; "addressLine": string }
  "Credentials": { "email": string; "password": string }
  "RefreshRequest": { "refreshToken": string }
  "MergeIssue": { "variantId": string; "code": string; "requestedQuantity": number; "savedQuantity": number }
  "SessionResponse": { "accessToken": string; "refreshToken": string; "expiresIn": number; "cartMergeIssues": Array<Schemas["MergeIssue"]> }
  "PasswordResetRequest": { "email": string }
  "ChallengeResponse": { "challengeId": string }
  "PasswordResetConfirm": { "challengeId": string; "token": string; "password": string; "code": string }
  "PhoneVerifyRequest": { "challengeId": string; "code": string; "guestSession"?: string | null }
  "PhoneVerifiedResponse": { "phone": string; "checkoutProof"?: string | null }
  "PhoneRequest": { "phone": string; "guestSession"?: string | null }
  "LoginRequest": { "email": string; "password": string; "guestCartToken"?: string | null }
  "ParcelInspection": { "items": Array<Schemas["ParcelLine"]> }
  "ParcelLine": { "orderItemId": string; "quantity": number; "condition": "SELLABLE" | "DAMAGED" | "MISSING" }
  "InspectionResult": { "id": string; "items": Array<Schemas["ParcelLine"]> }
  "ShipmentChange": { "status": "SHIPPED" | "OUT_FOR_DELIVERY" | "DELIVERED" | "DELIVERY_FAILED" | "RETURN_TO_SENDER"; "detail": string; "returnCause"?: "CUSTOMER_REFUSED" | "CUSTOMER_UNREACHABLE" | "SHOP_FAULT" | "CARRIER_FAULT" }
  "ShipmentEvent": { "status": "SHIPPED" | "OUT_FOR_DELIVERY" | "DELIVERED" | "DELIVERY_FAILED" | "RETURN_TO_SENDER"; "detail": string; "createdAt": string }
  "ShipmentView": { "id": string; "orderId": string; "carrier": string; "trackingNumber": string; "status": "SHIPPED" | "OUT_FOR_DELIVERY" | "DELIVERED" | "DELIVERY_FAILED" | "RETURN_TO_SENDER"; "returnCause"?: "CUSTOMER_REFUSED" | "CUSTOMER_UNREACHABLE" | "SHOP_FAULT" | "CARRIER_FAULT"; "deliveredAt"?: string | null; "events": Array<Schemas["ShipmentEvent"]> }
  "ReviewDecision": { "decision": "PUBLISH" | "REJECT"; "note": string }
  "ReturnDecision": { "action": "APPROVE" | "REJECT" | "INSPECT_ACCEPTED" | "INSPECT_REJECTED" | "DISPATCH_EXCHANGE"; "note": string; "trackingNumber"?: string | null }
  "RefundInput": { "orderId": string; "returnId"?: string | null; "amount": number; "reason": string }
  "RefundView": { "id": string; "orderId": string; "returnId"?: string | null; "amount": number; "currency": "USD" | "KHR"; "reason": string; "approvedAt": string; "reference"?: string | null; "settledAt"?: string | null }
  "RefundSettlement": { "reference": string }
  "ResolvePaymentReview": { "decision": "CONFIRM" | "REFUND" | "REJECT"; "reason": string }
  "BakongReceipt": { "hash": string; "amount": number; "currency": "USD" | "KHR"; "receiver": string; "createdAt"?: string | null; "acknowledgedAt"?: string | null }
  "PaymentReview": { "id": string; "orderId": string; "reason": string; "receipt"?: Schemas["BakongReceipt"] | null; "observedAt": string; "resolvedAt"?: string | null; "resolution"?: "CONFIRM" | "REFUND" | "REJECT" }
  "TransitionOrder": { "status": "PREPARING" | "CANCELLED"; "reason": string }
  "ShipOrder": { "carrier": string; "trackingNumber": string }
  "CashCollection": { "reference": string }
  "LocationCreate": { "parentId"?: string | null; "level": "PROVINCE" | "DISTRICT" | "COMMUNE"; "code": string; "nameEn": string; "nameKm": string }
  "StockAdjustment": { "variantId": string; "delta": number; "reason": string }
  "StockBalance": { "variantId": string; "onHand": number; "reserved": number; "lowThreshold": number; "available": number }
  "ExchangeRateInput": { "khrPerUsd": number }
  "RateResponse": { "id": number; "khrPerUsd": number; "createdAt": string }
  "ProfilePatch": { "displayName"?: string | null; "language"?: string | null }
  "ProfileResponse": { "id": string; "email": string; "role": "CUSTOMER" | "STAFF" | "ADMIN"; "displayName"?: string | null; "language": string; "verifiedPhone"?: string | null; "phoneVerified": boolean; "phoneVerifiedAt"?: string | null }
  "ImageAltText": { "altEn": string; "altKm": string }
  "LocationNames": { "nameEn": string; "nameKm": string }
  "StockThreshold": { "threshold": number }
  "PageResponseProductSummary": { "items": Array<Schemas["ProductSummary"]>; "page": number; "pageSize": number; "total": number }
  "ProductSummary": { "id": string; "slug": string; "nameEn": string; "nameKm": string; "minPriceUsd"?: number | null; "minPriceKhr"?: number | null }
  "PageResponseReviewView": { "items": Array<Schemas["ReviewView"]>; "page": number; "pageSize": number; "total": number }
  "PageResponseOrderResponse": { "items": Array<Schemas["OrderResponse"]>; "page": number; "pageSize": number; "total": number }
  "InvoiceResponse": { "invoiceNumber": string; "issuedAt": string; "orderNumber": string; "storeName": string; "totals": Schemas["OrderTotals"]; "recipient": Schemas["ShippingAddress"]; "items": Array<Schemas["OrderLine"]> }
  "WishlistResponse": { "productId": string; "slug": string; "nameEn": string; "nameKm": string }
  "PageResponseAccountResponse": { "items": Array<Schemas["AccountResponse"]>; "page": number; "pageSize": number; "total": number }
  "EnumEntriesDeliveryZone": { "empty"?: boolean; "first"?: "PHNOM_PENH" | "PROVINCES"; "last"?: "PHNOM_PENH" | "PROVINCES" }
  "PageResponseReviewModerationView": { "items": Array<Schemas["ReviewModerationView"]>; "page": number; "pageSize": number; "total": number }
  "SalesRow": { "period": string; "currency": "USD" | "KHR"; "orders": number; "gross": number; "refunds": number; "net": number }
  "PageResponseProductResponse": { "items": Array<Schemas["ProductResponse"]>; "page": number; "pageSize": number; "total": number }
  "OrderStatusCounts": { "total": number; "counts": { [key: string]: number } }
  "NotificationView": { "id": string; "channel": "EMAIL" | "SMS" | "TELEGRAM"; "state": "PENDING" | "SENT" | "FAILED"; "attempts": number; "nextAttemptAt": string; "sentAt"?: string | null }
  "StockMovement": { "id": number; "variantId": string; "holdId"?: string | null; "actorId"?: string | null; "kind": "ADJUST" | "RESERVE" | "COMMIT" | "RELEASE" | "RESTOCK"; "onHandDelta": number; "reservedDelta": number; "reason": string; "createdAt": string }
  "BakongBudgetView": { "requestsToday": number; "budgetRemaining": number; "dailyBudget": number; "retryAt"?: string | null }
  "AuditRecord": { "id": number; "actorId": string; "requestId": string; "method": string; "route": string; "phase": string; "httpStatus"?: number | null; "createdAt": string }
}

export interface Operations {
  "shippingZone": { input: { path: { "zone": "PHNOM_PENH" | "PROVINCES" } }; result: { status: 200; data: Schemas["DeliveryRateResponse"]; headers: Headers } }
  "changeDelivery": { input: { path: { "zone": "PHNOM_PENH" | "PROVINCES" }; body: Schemas["DeliveryRateInput"] }; result: { status: 200; data: Schemas["DeliveryRateResponse"]; headers: Headers } }
  "changeDelivery_1": { input: { path: { "zone": "PHNOM_PENH" | "PROVINCES" }; body: Schemas["DeliveryRateInput"] }; result: { status: 200; data: Schemas["DeliveryRateResponse"]; headers: Headers } }
  "addWish": { input: { path: { "productId": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "removeWish": { input: { path: { "productId": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "put": { input: { path: { "variantId": string }; header?: { "X-Guest-Cart"?: string }; body: Schemas["CartQuantity"] }; result: { status: 200; data: Schemas["CartResponse"]; headers: Headers } }
  "remove": { input: { path: { "variantId": string }; header?: { "X-Guest-Cart"?: string } }; result: { status: 200; data: Schemas["CartResponse"]; headers: Headers } }
  "adminTerm": { input: { path: { "kind": string; "id": string } }; result: { status: 200; data: Schemas["TermResponse"]; headers: Headers } }
  "updateTerm": { input: { path: { "kind": string; "id": string }; body: Schemas["TermInput"] }; result: { status: 200; data: Schemas["TermResponse"]; headers: Headers } }
  "removeTerm": { input: { path: { "kind": string; "id": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "patchTerm": { input: { path: { "kind": string; "id": string }; body: {  } }; result: { status: 200; data: Schemas["TermResponse"]; headers: Headers } }
  "changeRole": { input: { path: { "id": string }; body: Schemas["RoleChange"] }; result: { status: 200; data: Schemas["AccountResponse"]; headers: Headers } }
  "promotion": { input: { path: { "id": string } }; result: { status: 200; data: Schemas["PromotionResponse"]; headers: Headers } }
  "updatePromotion": { input: { path: { "id": string }; body: Schemas["PromotionInput"] }; result: { status: 200; data: Schemas["PromotionResponse"]; headers: Headers } }
  "archivePromotion": { input: { path: { "id": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "patchPromotion": { input: { path: { "id": string }; body: {  } }; result: { status: 200; data: Schemas["PromotionResponse"]; headers: Headers } }
  "adminProduct": { input: { path: { "id": string } }; result: { status: 200; data: Schemas["ProductResponse"]; headers: Headers } }
  "updateProduct": { input: { path: { "id": string }; body: Schemas["ProductInput"] }; result: { status: 200; data: Schemas["ProductResponse"]; headers: Headers } }
  "removeProduct": { input: { path: { "id": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "patchProduct": { input: { path: { "id": string }; body: {  } }; result: { status: 200; data: Schemas["ProductResponse"]; headers: Headers } }
  "variant": { input: { path: { "id": string; "variantId": string } }; result: { status: 200; data: Schemas["VariantResponse"]; headers: Headers } }
  "updateVariant": { input: { path: { "id": string; "variantId": string }; body: Schemas["VariantInput"] }; result: { status: 200; data: Schemas["VariantResponse"]; headers: Headers } }
  "removeVariant": { input: { path: { "id": string; "variantId": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "patchVariant": { input: { path: { "id": string; "variantId": string }; body: {  } }; result: { status: 200; data: Schemas["VariantResponse"]; headers: Headers } }
  "coupon": { input: { path: { "id": string } }; result: { status: 200; data: Schemas["CouponResponse"]; headers: Headers } }
  "updateCoupon": { input: { path: { "id": string }; body: Schemas["CouponInput"] }; result: { status: 200; data: Schemas["CouponResponse"]; headers: Headers } }
  "archiveCoupon": { input: { path: { "id": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "patchCoupon": { input: { path: { "id": string }; body: {  } }; result: { status: 200; data: Schemas["CouponResponse"]; headers: Headers } }
  "list": { input: { query?: { "page"?: number } }; result: { status: 200; data: Schemas["PageResponseOrderResponse"]; headers: Headers } }
  "place": { input: { header: { "X-Guest-Cart"?: string; "Idempotency-Key": string }; body: Schemas["PlaceOrderRequest"] }; result: { status: 201; data: Schemas["OrderCreated"]; headers: Headers } }
  "list_1": { input: { path: { "id": string }; header?: { "X-Guest-Order"?: string } }; result: { status: 200; data: Array<Schemas["ReturnView"]>; headers: Headers } }
  "request": { input: { path: { "id": string }; header?: { "X-Guest-Order"?: string }; body: Schemas["ReturnInput"] }; result: { status: 201; data: Schemas["ReturnView"]; headers: Headers } }
  "renew": { input: { path: { "id": string }; header?: { "X-Guest-Order"?: string } }; result: { status: 200; data: Schemas["PaymentView"]; headers: Headers } }
  "submit": { input: { path: { "id": string; "itemId": string }; header?: { "X-Guest-Order"?: string }; body: Schemas["ReviewInput"] }; result: { status: 201; data: Schemas["ReviewModerationView"]; headers: Headers } }
  "recoverGuestOrder": { input: { path: { "id": string }; body: Schemas["GuestOrderRecovery"] }; result: { status: 200; data: Schemas["RecoveredGuestOrder"]; headers: Headers } }
  "cancel": { input: { path: { "id": string }; header?: { "X-Guest-Order"?: string }; body: Schemas["OrderAction"] }; result: { status: 200; data: Schemas["OrderResponse"]; headers: Headers } }
  "addresses": { input: {  }; result: { status: 200; data: Array<Schemas["AddressResponse"]>; headers: Headers } }
  "createAddress": { input: { body: Schemas["AddressRequest"] }; result: { status: 201; data: Schemas["AddressResponse"]; headers: Headers } }
  "quote": { input: { header?: { "X-Guest-Cart"?: string }; body: Schemas["QuoteRequest"] }; result: { status: 200; data: Schemas["OrderTotals"]; headers: Headers } }
  "register": { input: { body: Schemas["Credentials"] }; result: { status: 201; data: Schemas["AccountResponse"]; headers: Headers } }
  "refresh": { input: { body: Schemas["RefreshRequest"] }; result: { status: 200; data: Schemas["SessionResponse"]; headers: Headers } }
  "requestReset": { input: { body: Schemas["PasswordResetRequest"] }; result: { status: 202; data: Schemas["ChallengeResponse"]; headers: Headers } }
  "reset": { input: { body: Schemas["PasswordResetConfirm"] }; result: { status: 204; data: undefined; headers: Headers } }
  "verifyPhone": { input: { body: Schemas["PhoneVerifyRequest"] }; result: { status: 200; data: Schemas["PhoneVerifiedResponse"]; headers: Headers } }
  "requestPhone": { input: { body: Schemas["PhoneRequest"] }; result: { status: 202; data: Schemas["ChallengeResponse"]; headers: Headers } }
  "logout": { input: { body: Schemas["RefreshRequest"] }; result: { status: 204; data: undefined; headers: Headers } }
  "login": { input: { body: Schemas["LoginRequest"] }; result: { status: 200; data: Schemas["SessionResponse"]; headers: Headers } }
  "adminTerms": { input: { path: { "kind": string } }; result: { status: 200; data: Array<Schemas["TermResponse"]>; headers: Headers } }
  "createTerm": { input: { path: { "kind": string }; body: Schemas["TermInput"] }; result: { status: 201; data: Schemas["TermResponse"]; headers: Headers } }
  "inspect": { input: { path: { "id": string }; header: { "Idempotency-Key": string }; body: Schemas["ParcelInspection"] }; result: { status: 200; data: Schemas["InspectionResult"]; headers: Headers } }
  "event": { input: { path: { "id": string }; body: Schemas["ShipmentChange"] }; result: { status: 200; data: Schemas["ShipmentView"]; headers: Headers } }
  "moderate": { input: { path: { "id": string }; body: Schemas["ReviewDecision"] }; result: { status: 200; data: Schemas["ReviewModerationView"]; headers: Headers } }
  "decide": { input: { path: { "id": string }; body: Schemas["ReturnDecision"] }; result: { status: 200; data: Schemas["ReturnView"]; headers: Headers } }
  "refunds": { input: { query?: { "page"?: number } }; result: { status: 200; data: Array<Schemas["RefundView"]>; headers: Headers } }
  "approve": { input: { header: { "Idempotency-Key": string }; body: Schemas["RefundInput"] }; result: { status: 201; data: Schemas["RefundView"]; headers: Headers } }
  "settle": { input: { path: { "id": string }; body: Schemas["RefundSettlement"] }; result: { status: 200; data: Schemas["RefundView"]; headers: Headers } }
  "promotions": { input: { query?: { "page"?: number } }; result: { status: 200; data: Array<Schemas["PromotionResponse"]>; headers: Headers } }
  "createPromotion": { input: { body: Schemas["PromotionInput"] }; result: { status: 201; data: Schemas["PromotionResponse"]; headers: Headers } }
  "adminProducts": { input: { query?: { "page"?: number; "sizePerPage"?: number } }; result: { status: 200; data: Schemas["PageResponseProductResponse"]; headers: Headers } }
  "createProduct": { input: { body: Schemas["ProductInput"] }; result: { status: 201; data: Schemas["ProductResponse"]; headers: Headers } }
  "variants": { input: { path: { "id": string } }; result: { status: 200; data: Array<Schemas["VariantResponse"]>; headers: Headers } }
  "createVariant": { input: { path: { "id": string }; body: Schemas["VariantInput"] }; result: { status: 201; data: Schemas["VariantResponse"]; headers: Headers } }
  "images": { input: { path: { "id": string } }; result: { status: 200; data: Array<Schemas["ImageResponse"]>; headers: Headers } }
  "addImage": { input: { path: { "id": string }; query: { "altEn": string; "altKm": string }; body?: { "file": Blob } }; result: { status: 201; data: Schemas["ImageResponse"]; headers: Headers } }
  "resolve": { input: { path: { "id": string }; body: Schemas["ResolvePaymentReview"] }; result: { status: 200; data: Schemas["PaymentReview"]; headers: Headers } }
  "transition": { input: { path: { "id": string }; body: Schemas["TransitionOrder"] }; result: { status: 200; data: Schemas["OrderResponse"]; headers: Headers } }
  "ship": { input: { path: { "id": string }; body: Schemas["ShipOrder"] }; result: { status: 201; data: Schemas["ShipmentView"]; headers: Headers } }
  "prepare": { input: { path: { "id": string }; body: Schemas["OrderAction"] }; result: { status: 200; data: Schemas["OrderResponse"]; headers: Headers } }
  "reconcile": { input: { path: { "id": string } }; result: { status: 202; data: undefined; headers: Headers } }
  "collect": { input: { path: { "id": string }; body: Schemas["CashCollection"] }; result: { status: 200; data: Schemas["OrderResponse"]; headers: Headers } }
  "adminCancel": { input: { path: { "id": string }; body: Schemas["OrderAction"] }; result: { status: 200; data: Schemas["OrderResponse"]; headers: Headers } }
  "retry": { input: { path: { "id": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "adminLocations": { input: { query?: { "parentId"?: string } }; result: { status: 200; data: Array<Schemas["LocationResponse"]>; headers: Headers } }
  "addLocation": { input: { body: Schemas["LocationCreate"] }; result: { status: 201; data: Schemas["LocationResponse"]; headers: Headers } }
  "adjust": { input: { body: Schemas["StockAdjustment"] }; result: { status: 200; data: Schemas["StockBalance"]; headers: Headers } }
  "rates": { input: {  }; result: { status: 200; data: Array<Schemas["RateResponse"]>; headers: Headers } }
  "changeRate": { input: { body: Schemas["ExchangeRateInput"] }; result: { status: 201; data: Schemas["RateResponse"]; headers: Headers } }
  "coupons": { input: { query?: { "page"?: number } }; result: { status: 200; data: Array<Schemas["CouponResponse"]>; headers: Headers } }
  "createCoupon": { input: { body: Schemas["CouponInput"] }; result: { status: 201; data: Schemas["CouponResponse"]; headers: Headers } }
  "profile": { input: {  }; result: { status: 200; data: Schemas["ProfileResponse"]; headers: Headers } }
  "updateProfile": { input: { body: Schemas["ProfilePatch"] }; result: { status: 200; data: Schemas["ProfileResponse"]; headers: Headers } }
  "remove_1": { input: { path: { "id": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "edit": { input: { path: { "id": string }; body: Schemas["ReviewInput"] }; result: { status: 200; data: Schemas["ReviewModerationView"]; headers: Headers } }
  "address": { input: { path: { "id": string } }; result: { status: 200; data: Schemas["AddressResponse"]; headers: Headers } }
  "deleteAddress": { input: { path: { "id": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "updateAddress": { input: { path: { "id": string }; body: Schemas["AddressRequest"] }; result: { status: 200; data: Schemas["AddressResponse"]; headers: Headers } }
  "account": { input: { path: { "id": string } }; result: { status: 200; data: Schemas["AccountResponse"]; headers: Headers } }
  "updateProfile_1": { input: { path: { "id": string }; body: Schemas["ProfilePatch"] }; result: { status: 200; data: Schemas["ProfileResponse"]; headers: Headers } }
  "shipment": { input: { path: { "id": string } }; result: { status: 200; data: Schemas["ShipmentView"]; headers: Headers } }
  "updateShipment": { input: { path: { "id": string }; body: Schemas["ShipOrder"] }; result: { status: 200; data: Schemas["ShipmentView"]; headers: Headers } }
  "image": { input: { path: { "id": string; "imageId": string } }; result: { status: 200; data: Schemas["ImageResponse"]; headers: Headers } }
  "removeImage": { input: { path: { "id": string; "imageId": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "updateImage": { input: { path: { "id": string; "imageId": string }; body: Schemas["ImageAltText"] }; result: { status: 200; data: Schemas["ImageResponse"]; headers: Headers } }
  "adminLocation": { input: { path: { "id": string } }; result: { status: 200; data: Schemas["LocationResponse"]; headers: Headers } }
  "deleteLocation": { input: { path: { "id": string } }; result: { status: 204; data: undefined; headers: Headers } }
  "renameLocation": { input: { path: { "id": string }; body: Schemas["LocationNames"] }; result: { status: 200; data: Schemas["LocationResponse"]; headers: Headers } }
  "threshold": { input: { path: { "variantId": string }; body: Schemas["StockThreshold"] }; result: { status: 200; data: Schemas["StockBalance"]; headers: Headers } }
  "terms": { input: { path: { "kind": string } }; result: { status: 200; data: Array<Schemas["TermResponse"]>; headers: Headers } }
  "term": { input: { path: { "kind": string; "id": string } }; result: { status: 200; data: Schemas["TermResponse"]; headers: Headers } }
  "get": { input: { path: { "id": string }; header?: { "X-Guest-Order"?: string } }; result: { status: 200; data: Schemas["ReturnView"]; headers: Headers } }
  "browse": { input: { query?: { "q"?: string; "category"?: string; "size"?: string; "color"?: string; "minPrice"?: number; "maxPrice"?: number; "sort"?: string; "page"?: number; "sizePerPage"?: number } }; result: { status: 200; data: Schemas["PageResponseProductSummary"]; headers: Headers } }
  "product": { input: { path: { "slug": string } }; result: { status: 200; data: Schemas["ProductResponse"]; headers: Headers } }
  "publicReviews": { input: { path: { "id": string }; query?: { "page"?: number } }; result: { status: 200; data: Schemas["PageResponseReviewView"]; headers: Headers } }
  "get_1": { input: { path: { "id": string }; header?: { "X-Guest-Order"?: string } }; result: { status: 200; data: Schemas["OrderResponse"]; headers: Headers } }
  "tracking": { input: { path: { "id": string }; header?: { "X-Guest-Order"?: string } }; result: { status: 200; data: Schemas["ShipmentView"]; headers: Headers } }
  "view": { input: { path: { "id": string }; header?: { "X-Guest-Order"?: string } }; result: { status: 200; data: Schemas["PaymentView"]; headers: Headers } }
  "invoice": { input: { path: { "id": string }; header?: { "X-Guest-Order"?: string } }; result: { status: 200; data: Schemas["InvoiceResponse"]; headers: Headers } }
  "deliveryAddress": { input: { path: { "id": string }; header?: { "X-Guest-Order"?: string } }; result: { status: 200; data: Schemas["ShippingAddress"]; headers: Headers } }
  "wishlist": { input: {  }; result: { status: 200; data: Array<Schemas["WishlistResponse"]>; headers: Headers } }
  "locations": { input: { query?: { "parentId"?: string } }; result: { status: 200; data: Array<Schemas["LocationResponse"]>; headers: Headers } }
  "cart": { input: { header?: { "X-Guest-Cart"?: string } }; result: { status: 200; data: Schemas["CartResponse"]; headers: Headers } }
  "users": { input: { query?: { "page"?: number } }; result: { status: 200; data: Schemas["PageResponseAccountResponse"]; headers: Headers } }
  "shippingZones": { input: {  }; result: { status: 200; data: Schemas["EnumEntriesDeliveryZone"]; headers: Headers } }
  "ratesByZone": { input: {  }; result: { status: 200; data: Array<Schemas["DeliveryRateResponse"]>; headers: Headers } }
  "shippingZone_1": { input: { path: { "zone": "PHNOM_PENH" | "PROVINCES" } }; result: { status: 200; data: Schemas["DeliveryRateResponse"]; headers: Headers } }
  "moderation": { input: { query?: { "state"?: "PENDING" | "PUBLISHED" | "REJECTED" | "REMOVED"; "page"?: number } }; result: { status: 200; data: Schemas["PageResponseReviewModerationView"]; headers: Headers } }
  "staffList": { input: { query?: { "page"?: number } }; result: { status: 200; data: Array<Schemas["ReturnView"]>; headers: Headers } }
  "sales": { input: { query: { "from": string; "to": string; "groupBy"?: "DAY" | "MONTH" | "TOTAL" } }; result: { status: 200; data: Array<Schemas["SalesRow"]>; headers: Headers } }
  "reviews": { input: {  }; result: { status: 200; data: Array<Schemas["PaymentReview"]>; headers: Headers } }
  "adminOrders": { input: { query?: { "page"?: number; "status"?: "AWAITING_PAYMENT" | "CONFIRMED" | "PREPARING" | "SHIPPED" | "OUT_FOR_DELIVERY" | "DELIVERED" | "DELIVERY_FAILED" | "RETURN_TO_SENDER" | "CANCELLED" | "EXPIRED" | "REVIEW_REQUIRED" | "REJECTED"; "createdFrom"?: string; "createdBefore"?: string; "search"?: string } }; result: { status: 200; data: Schemas["PageResponseOrderResponse"]; headers: Headers } }
  "adminOrder": { input: { path: { "id": string } }; result: { status: 200; data: Schemas["OrderResponse"]; headers: Headers } }
  "adminStatusCounts": { input: { query?: { "status"?: "AWAITING_PAYMENT" | "CONFIRMED" | "PREPARING" | "SHIPPED" | "OUT_FOR_DELIVERY" | "DELIVERED" | "DELIVERY_FAILED" | "RETURN_TO_SENDER" | "CANCELLED" | "EXPIRED" | "REVIEW_REQUIRED" | "REJECTED"; "createdFrom"?: string; "createdBefore"?: string; "search"?: string } }; result: { status: 200; data: Schemas["OrderStatusCounts"]; headers: Headers } }
  "list_2": { input: {  }; result: { status: 200; data: Array<Schemas["NotificationView"]>; headers: Headers } }
  "balances": { input: { query?: { "after"?: string; "limit"?: number } }; result: { status: 200; data: Array<Schemas["StockBalance"]>; headers: Headers } }
  "movements": { input: { query: { "variantId": string; "before"?: number; "limit"?: number } }; result: { status: 200; data: Array<Schemas["StockMovement"]>; headers: Headers } }
  "bakongBudget": { input: {  }; result: { status: 200; data: Schemas["BakongBudgetView"]; headers: Headers } }
  "audit": { input: { query?: { "before"?: number } }; result: { status: 200; data: Array<Schemas["AuditRecord"]>; headers: Headers } }
}

interface Route { path: string; method: string; media?: string; jsonStatuses: number[] }

export const routes: Record<keyof Operations, Route> = {
  "shippingZone": {
    "path": "/api/v1/admin/shipping-rates/{zone}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "changeDelivery": {
    "path": "/api/v1/admin/shipping-rates/{zone}",
    "method": "PUT",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "changeDelivery_1": {
    "path": "/api/v1/admin/shipping-rates/{zone}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "addWish": {
    "path": "/api/v1/me/wishlist/{productId}",
    "method": "PUT",
    "jsonStatuses": []
  },
  "removeWish": {
    "path": "/api/v1/me/wishlist/{productId}",
    "method": "DELETE",
    "jsonStatuses": []
  },
  "put": {
    "path": "/api/v1/cart/items/{variantId}",
    "method": "PUT",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "remove": {
    "path": "/api/v1/cart/items/{variantId}",
    "method": "DELETE",
    "jsonStatuses": [
      200
    ]
  },
  "adminTerm": {
    "path": "/api/v1/admin/{kind}/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "updateTerm": {
    "path": "/api/v1/admin/{kind}/{id}",
    "method": "PUT",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "removeTerm": {
    "path": "/api/v1/admin/{kind}/{id}",
    "method": "DELETE",
    "jsonStatuses": []
  },
  "patchTerm": {
    "path": "/api/v1/admin/{kind}/{id}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "changeRole": {
    "path": "/api/v1/admin/users/{id}/role",
    "method": "PUT",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "promotion": {
    "path": "/api/v1/admin/promotions/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "updatePromotion": {
    "path": "/api/v1/admin/promotions/{id}",
    "method": "PUT",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "archivePromotion": {
    "path": "/api/v1/admin/promotions/{id}",
    "method": "DELETE",
    "jsonStatuses": []
  },
  "patchPromotion": {
    "path": "/api/v1/admin/promotions/{id}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "adminProduct": {
    "path": "/api/v1/admin/products/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "updateProduct": {
    "path": "/api/v1/admin/products/{id}",
    "method": "PUT",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "removeProduct": {
    "path": "/api/v1/admin/products/{id}",
    "method": "DELETE",
    "jsonStatuses": []
  },
  "patchProduct": {
    "path": "/api/v1/admin/products/{id}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "variant": {
    "path": "/api/v1/admin/products/{id}/variants/{variantId}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "updateVariant": {
    "path": "/api/v1/admin/products/{id}/variants/{variantId}",
    "method": "PUT",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "removeVariant": {
    "path": "/api/v1/admin/products/{id}/variants/{variantId}",
    "method": "DELETE",
    "jsonStatuses": []
  },
  "patchVariant": {
    "path": "/api/v1/admin/products/{id}/variants/{variantId}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "coupon": {
    "path": "/api/v1/admin/coupons/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "updateCoupon": {
    "path": "/api/v1/admin/coupons/{id}",
    "method": "PUT",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "archiveCoupon": {
    "path": "/api/v1/admin/coupons/{id}",
    "method": "DELETE",
    "jsonStatuses": []
  },
  "patchCoupon": {
    "path": "/api/v1/admin/coupons/{id}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "list": {
    "path": "/api/v1/orders",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "place": {
    "path": "/api/v1/orders",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "list_1": {
    "path": "/api/v1/orders/{id}/returns",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "request": {
    "path": "/api/v1/orders/{id}/returns",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "renew": {
    "path": "/api/v1/orders/{id}/payment/renew",
    "method": "POST",
    "jsonStatuses": [
      200
    ]
  },
  "submit": {
    "path": "/api/v1/orders/{id}/items/{itemId}/review",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "recoverGuestOrder": {
    "path": "/api/v1/orders/{id}/guest-recovery",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "cancel": {
    "path": "/api/v1/orders/{id}/cancel",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "addresses": {
    "path": "/api/v1/me/addresses",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "createAddress": {
    "path": "/api/v1/me/addresses",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "quote": {
    "path": "/api/v1/checkout/quote",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "register": {
    "path": "/api/v1/auth/register",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "refresh": {
    "path": "/api/v1/auth/refresh",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "requestReset": {
    "path": "/api/v1/auth/password-reset/request",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      202
    ]
  },
  "reset": {
    "path": "/api/v1/auth/password-reset/confirm",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": []
  },
  "verifyPhone": {
    "path": "/api/v1/auth/otp/verify",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "requestPhone": {
    "path": "/api/v1/auth/otp/request",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      202
    ]
  },
  "logout": {
    "path": "/api/v1/auth/logout",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": []
  },
  "login": {
    "path": "/api/v1/auth/login",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "adminTerms": {
    "path": "/api/v1/admin/{kind}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "createTerm": {
    "path": "/api/v1/admin/{kind}",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "inspect": {
    "path": "/api/v1/admin/shipments/{id}/return-inspections",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "event": {
    "path": "/api/v1/admin/shipments/{id}/events",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "moderate": {
    "path": "/api/v1/admin/reviews/{id}/moderation",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "decide": {
    "path": "/api/v1/admin/returns/{id}/transitions",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "refunds": {
    "path": "/api/v1/admin/refunds",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "approve": {
    "path": "/api/v1/admin/refunds",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "settle": {
    "path": "/api/v1/admin/refunds/{id}/settle",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "promotions": {
    "path": "/api/v1/admin/promotions",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "createPromotion": {
    "path": "/api/v1/admin/promotions",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "adminProducts": {
    "path": "/api/v1/admin/products",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "createProduct": {
    "path": "/api/v1/admin/products",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "variants": {
    "path": "/api/v1/admin/products/{id}/variants",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "createVariant": {
    "path": "/api/v1/admin/products/{id}/variants",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "images": {
    "path": "/api/v1/admin/products/{id}/images",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "addImage": {
    "path": "/api/v1/admin/products/{id}/images",
    "method": "POST",
    "media": "multipart/form-data",
    "jsonStatuses": [
      201
    ]
  },
  "resolve": {
    "path": "/api/v1/admin/payment-reviews/{id}/resolve",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "transition": {
    "path": "/api/v1/admin/orders/{id}/transitions",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "ship": {
    "path": "/api/v1/admin/orders/{id}/shipments",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "prepare": {
    "path": "/api/v1/admin/orders/{id}/prepare",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "reconcile": {
    "path": "/api/v1/admin/orders/{id}/payment/reconcile",
    "method": "POST",
    "jsonStatuses": []
  },
  "collect": {
    "path": "/api/v1/admin/orders/{id}/cod-collection",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "adminCancel": {
    "path": "/api/v1/admin/orders/{id}/cancel",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "retry": {
    "path": "/api/v1/admin/notifications/{id}/retry",
    "method": "POST",
    "jsonStatuses": []
  },
  "adminLocations": {
    "path": "/api/v1/admin/locations",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "addLocation": {
    "path": "/api/v1/admin/locations",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "adjust": {
    "path": "/api/v1/admin/inventory/adjustments",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "rates": {
    "path": "/api/v1/admin/exchange-rates",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "changeRate": {
    "path": "/api/v1/admin/exchange-rates",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "coupons": {
    "path": "/api/v1/admin/coupons",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "createCoupon": {
    "path": "/api/v1/admin/coupons",
    "method": "POST",
    "media": "application/json",
    "jsonStatuses": [
      201
    ]
  },
  "profile": {
    "path": "/api/v1/me",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "updateProfile": {
    "path": "/api/v1/me",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "remove_1": {
    "path": "/api/v1/me/reviews/{id}",
    "method": "DELETE",
    "jsonStatuses": []
  },
  "edit": {
    "path": "/api/v1/me/reviews/{id}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "address": {
    "path": "/api/v1/me/addresses/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "deleteAddress": {
    "path": "/api/v1/me/addresses/{id}",
    "method": "DELETE",
    "jsonStatuses": []
  },
  "updateAddress": {
    "path": "/api/v1/me/addresses/{id}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "account": {
    "path": "/api/v1/admin/users/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "updateProfile_1": {
    "path": "/api/v1/admin/users/{id}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "shipment": {
    "path": "/api/v1/admin/shipments/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "updateShipment": {
    "path": "/api/v1/admin/shipments/{id}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "image": {
    "path": "/api/v1/admin/products/{id}/images/{imageId}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "removeImage": {
    "path": "/api/v1/admin/products/{id}/images/{imageId}",
    "method": "DELETE",
    "jsonStatuses": []
  },
  "updateImage": {
    "path": "/api/v1/admin/products/{id}/images/{imageId}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "adminLocation": {
    "path": "/api/v1/admin/locations/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "deleteLocation": {
    "path": "/api/v1/admin/locations/{id}",
    "method": "DELETE",
    "jsonStatuses": []
  },
  "renameLocation": {
    "path": "/api/v1/admin/locations/{id}",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "threshold": {
    "path": "/api/v1/admin/inventory/{variantId}/threshold",
    "method": "PATCH",
    "media": "application/json",
    "jsonStatuses": [
      200
    ]
  },
  "terms": {
    "path": "/api/v1/{kind}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "term": {
    "path": "/api/v1/{kind}/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "get": {
    "path": "/api/v1/returns/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "browse": {
    "path": "/api/v1/products",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "product": {
    "path": "/api/v1/products/{slug}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "publicReviews": {
    "path": "/api/v1/products/{id}/reviews",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "get_1": {
    "path": "/api/v1/orders/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "tracking": {
    "path": "/api/v1/orders/{id}/tracking",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "view": {
    "path": "/api/v1/orders/{id}/payment",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "invoice": {
    "path": "/api/v1/orders/{id}/invoice",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "deliveryAddress": {
    "path": "/api/v1/orders/{id}/address",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "wishlist": {
    "path": "/api/v1/me/wishlist",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "locations": {
    "path": "/api/v1/locations",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "cart": {
    "path": "/api/v1/cart",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "users": {
    "path": "/api/v1/admin/users",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "shippingZones": {
    "path": "/api/v1/admin/shipping-zones",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "ratesByZone": {
    "path": "/api/v1/admin/shipping-rates",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "shippingZone_1": {
    "path": "/api/v1/admin/shipping-zones/{zone}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "moderation": {
    "path": "/api/v1/admin/reviews",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "staffList": {
    "path": "/api/v1/admin/returns",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "sales": {
    "path": "/api/v1/admin/reports/sales",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "reviews": {
    "path": "/api/v1/admin/payment-reviews",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "adminOrders": {
    "path": "/api/v1/admin/orders",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "adminOrder": {
    "path": "/api/v1/admin/orders/{id}",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "adminStatusCounts": {
    "path": "/api/v1/admin/orders/status-counts",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "list_2": {
    "path": "/api/v1/admin/notifications",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "balances": {
    "path": "/api/v1/admin/inventory",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "movements": {
    "path": "/api/v1/admin/inventory/movements",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "bakongBudget": {
    "path": "/api/v1/admin/bakong-budget",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  },
  "audit": {
    "path": "/api/v1/admin/audit-events",
    "method": "GET",
    "jsonStatuses": [
      200
    ]
  }
}
