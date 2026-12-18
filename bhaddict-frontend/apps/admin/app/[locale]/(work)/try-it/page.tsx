import Link from 'next/link'

export default async function TryIt({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  return <article className="panel stack">
    <h1>Try it</h1><p>Follow a test cash-on-delivery order from checkout to delivery.</p>
    <ol className="order-timeline">
      <li>Open the <a href={`${process.env.BHADDICT_STOREFRONT_ORIGIN ?? 'http://localhost:3000'}/${locale}/products`}>storefront</a>, choose an in-stock size and color, and add it to your cart.</li>
      <li>Check out as a guest. Enter your test delivery address, verify your phone, and choose <strong>Cash on delivery</strong>. Check the total, then place the order.</li>
      <li>Copy the order number. In <Link href={`/${locale}/orders`}>Orders</Link>, search for that number and select <strong>Prepare</strong>.</li>
      <li>Select <strong>Ship</strong>, enter a test carrier and tracking number, and save the shipment.</li>
      <li>Open the same order and select <strong>Mark delivered</strong>. Use <strong>Record cash</strong> to enter a test receipt reference and confirm the payment.</li>
      <li>Check the order timeline in admin and refresh the customer’s tracking page. Both should show Delivered.</li>
    </ol>
  </article>
}
