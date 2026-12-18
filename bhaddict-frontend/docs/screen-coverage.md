# Screen coverage

| App and screen | Coverage | Notes |
| --- | --- | --- |
| Storefront home and collections | Partial | Bilingual home and collection pages. The API has no collection-specific product browse. |
| Product list and detail | Built | Search, filters, paging, USD/KHR, gallery, stock and variant selection, size guide, reviews and wishlist. |
| Cart and checkout | Built | Guest/account cart, merge at sign-in, phone OTP, location selection, quote, coupon and payment choice. |
| KHQR payment | Partial | Polling and renewal are built. Banking app links require a Bakong API request. |
| Sign-in, registration and password reset | Built | Backend authentication and reset flow. |
| Profile, addresses, wishlist and order history | Built | Customer account screens. |
| Order tracking, invoice, cancellation and guest recovery | Built | Backend order access and guest credential rotation. |
| Returns, exchanges and customer reviews | Built | Order actions are shown when eligible. |
| Support and policies | Partial | Launch placeholders are visible. |
| Admin sign-in and dashboard | Built | Role-aware access, sales, order counts, stock and payments needing review. |
| Admin orders and order timeline | Built | Server-side filters, status badges and order actions. |
| Admin shipment details and delivery actions | Partial | Linked by order for shipments dispatched through this app. Earlier shipments need an API lookup by order. |
| Admin products, variants, photos and catalog settings | Built | Bilingual edit forms, named sizes/colors and image upload. |
| Admin inventory, returns, refunds and payment review | Built | Backend operations with role and confirmation checks. |
| Admin customers, reports and settings | Built | Role management, CSV, rates, promotions, coupons, reviews, notifications and audit history. |
| Admin table controls | Partial | Orders search across all results. Other screens search and filter the records in the current API page. |
| Admin COD guide | Built | **Try it** walks through checkout, shipping, delivery and cash collection. |
| Banking app deep-link button | Not built | Requires a Bakong API call. |
