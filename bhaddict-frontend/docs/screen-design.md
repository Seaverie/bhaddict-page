# Bhaddict screen proposal

## Page map

Routes below are relative to each app. Both apps use the `/en` and `/km` locale prefixes.

| App | Routes |
| --- | --- |
| Storefront catalog | `/` home, `/products` browse/search, `/products/[slug]` product, `/collections` collections |
| Storefront purchase | `/cart`, `/checkout`, `/orders/[id]/payment`, `/orders/[id]` confirmation and tracking, `/orders/recover` |
| Storefront account | `/login`, `/register`, `/password-reset`, `/account`, `/account/addresses`, `/account/orders`, `/account/wishlist` |
| Storefront order and support | `/orders/[id]/invoice`, `/orders/[id]/returns`, `/orders/[id]/review`, `/policies/[slug]`, `/contact` |
| Admin operations | `/sign-in`, `/` dashboard, `/orders`, `/orders/[id]` with shipment timeline/actions, `/returns`, `/returns/[id]`, `/inventory` with balances and movements |
| Admin catalog | `/catalog/products`, `/catalog/products/[id]` with variants and image upload, `/catalog/[kind]` for categories, brands, collections, sizes, colors and size guides |
| Admin finance and settings | `/payment-reviews`, `/refunds`, `/promotions`, `/coupons`, `/settings/shipping-rates`, `/settings/exchange-rates`, `/reports/sales` |
| Admin oversight | `/reviews`, `/users`, `/notifications`, `/audit` |

Admin routes and controls follow backend permissions. Staff see the operational views and actions granted by the API. The admin app enforces the same access checks on its server, including on direct visits.

## Mobile wireframes

Brackets mark controls. Each new line represents a row in reading order.

### Home

```text
Bhaddict                         [EN/ខ្មែរ] [Cart]
[Search products]
┌─────────────────────────────────────────────┐
│ Text banner                    [Shop now]   │
└─────────────────────────────────────────────┘
Collections             [Collection] [Collection]
New arrivals                          [View all]
[Product cover + name]    [Product cover + name]
Price                     Price
[Shop]                [Account]          [Track]
```

### Product list

```text
Bhaddict                                  [Cart]
[Search in English or Khmer]
[Filters]                               [Sort ▾]
Selected filters                   [Clear all]
[Cover + name]                 [Cover + name]
Price                          Price
[Cover + name]                 [Cover + name]
Price                          Price
[Previous]              1 of 3              [Next]

Filter sheet
Category · Size · Color · Price range
[Clear]                           [Show results]
```

### Product page

```text
[Back]          Bhaddict                  [Cart]
[Main product image]                 [Wishlist]
[Image 1] [Image 2] [Image 3]
Product name / price
Color [Black] [Cream]
Size  [S] [M] [L]                   [Size guide]
Availability for selected variant
Description
Reviews                            [Read more]
                                   [Add to cart]
```

### Cart

```text
[Back]                  Cart
[Cover] Name / size / color        [Remove]
        Unit price               [−] 1 [+]
[Cover] Name / size / color        [Remove]
        Unit price               [−] 1 [+]
Stock or merge issues, when present
[Continue shopping]              [Checkout]
```

### Checkout

```text
[Back]                Checkout
[Continue as guest]                [Sign in]
Phone [                  ]         [Send code]
Code  [                  ]         [Verify]
[Saved address] or [New address]
[Province ▾] [District ▾] [Commune ▾]
[Recipient] [Street address]
[Coupon]                              [Apply]
( ) Bakong KHQR          ( ) Cash on delivery
[USD / KHR]
Order subtotal · Discount · Delivery · Payable
                                   [Place order]
```

### KHQR payment

```text
Order reference                    [View order]
Payable amount and currency
┌────────────────────────┐
│        KHQR image      │
└────────────────────────┘
Expires in 04:59 · Waiting for payment
[Open in banking app]        when API supports it
[Get new QR]                 on expiry
[Try status check again]     after a connection error
```

The screen polls the storefront backend route every five seconds while the payment is active. Paid, expired and pending-review states have separate messages. The countdown comes from the server expiry timestamp. The storefront server contacts Spring Boot for status.

### Order tracking

```text
[Back]                    Order reference
Payment status · Order status · Placed date
● Confirmed
● Preparing
● Shipped             Carrier and tracking number
○ Delivered
[Items]                 [Invoice]       [Address]
[Cancel] [Request return/exchange] [Leave review]
                     Actions appear when eligible
[Recover my order]              Order link + OTP
```

### Admin dashboard

```text
[Menu]                   Bhaddict Admin   [Account]
Today · Phnom Penh time
Sales by currency              [Sales report]
Orders by status               [Orders]
Low stock                      [Inventory]
Payments needing review        [Review queue]
Bakong requests remaining      Budget / Retry time
```

### Admin order detail

```text
[Orders]                 Order reference
Status · Payment method · Payment state
[Prepare] [Ship] [Record COD] [Cancel]
Confirm action → reason or amount when required
Items and server totals
Delivery details · masked phone
Shipment / carrier / tracking
[Add tracking event]
Order and shipment timeline
[Payment review] [Return] [Refund]
```

## Design and implementation choices

- White backgrounds, near-black text and cobalt blue for actions and focus. A single shared token file holds palette, type, spacing and radii. One shared wordmark renders “Bhaddict”.
- DM Sans for English and locally bundled Noto Sans Khmer for Khmer. Use about 1.7 line height in Khmer, allow labels to wrap, and avoid fixed text heights or clipped Khmer text. Verify at 320 pixels and with 200% zoom.
- Two product columns when space permits, single-column mobile forms, and actions at the bottom of product and checkout screens with safe-area spacing. Wider screens use side-by-side gallery and details, an order summary beside checkout, and an admin sidebar.
- Neutral local product images show the seeded product name and reserve space at a 4:5 aspect ratio. The shared UI includes form labels, visible focus, keyboard-friendly dialogs, inline errors and loading/empty states. Status always has a text label.
- The Next.js servers mediate Spring Boot requests. Sessions and guest credentials use secure HttpOnly cookies. Validate CSRF for mutations, restrict browser connections with CSP, and serialize rotation-capable guest requests per order so the next call uses the newest credential. Hide admin-only details at the server boundary.
- Shared client and UI packages serve both App Router apps. Use TanStack Query for interactive data, React Hook Form and Zod for forms, next-intl for locale routing and messages, and Playwright for the requested storefront and admin journeys after approval.
