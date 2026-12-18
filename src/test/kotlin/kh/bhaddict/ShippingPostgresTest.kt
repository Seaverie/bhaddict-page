package kh.bhaddict

import kh.bhaddict.auth.AuthService
import kh.bhaddict.auth.Credentials
import kh.bhaddict.cart.CartService
import kh.bhaddict.catalog.*
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.inventory.InventoryRepository
import kh.bhaddict.inventory.InventoryService
import kh.bhaddict.orders.*
import kh.bhaddict.shipping.*
import kh.bhaddict.users.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import java.math.BigDecimal
import java.util.UUID

class ShippingPostgresTest {
    @Test
    fun `manual delivery records cash and returned parcels restock only inspected sellable units`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password).use { app ->
                val orders = app.getBean(OrderService::class.java)
                val shipping = app.getBean(ShippingService::class.java)
                val catalog = app.getBean(CatalogService::class.java)
                val users = app.getBean(UserService::class.java)
                val inventory = app.getBean(InventoryService::class.java)
                val balances = app.getBean(InventoryRepository::class.java)
                val jdbc = app.getBean(JdbcTemplate::class.java)
                val actor = app.getBean(AuthService::class.java).register(Credentials("shipping@example.com", "a strong password")).id
                val size = catalog.saveTerm(TermKind.SIZE, null, TermInput("m", "M", "M")).id
                val color = catalog.saveTerm(TermKind.COLOR, null, TermInput("black", "Black", "ខ្មៅ")).id
                val product = catalog.saveProduct(null, ProductInput("tee", "T-shirt", "អាវយឺត", "Cotton", "កប្បាស", active = true)).id
                val variant = catalog.saveVariant(product, null, VariantInput(size, color, "TEE-M-BLK", BigDecimal("12.50"))).id
                inventory.adjust(variant, 10, actor, "Fixture stock")
                val province = users.addLocation(LocationCreate(null, LocationLevel.PROVINCE, "12", "Phnom Penh", "ភ្នំពេញ")).id
                val district = users.addLocation(LocationCreate(province, LocationLevel.DISTRICT, "1201", "Chamkar Mon", "ចំការមន")).id
                val commune = users.addLocation(LocationCreate(district, LocationLevel.COMMUNE, "120101", "Tonle Bassac", "ទន្លេបាសាក់")).id
                val address = AddressRequest(province, district, commune, "សុភា", "+85512345678", "Street 21")
                verifyCheckoutFixture(app, actor, address.recipientPhone)
                fun ship(quantity: Int): Pair<OrderResponse, ShipmentView> {
                    app.getBean(CartService::class.java).put(actor, null, variant, quantity)
                    val order = orders.place(actor, null, UUID.randomUUID().toString(),
                        PlaceOrderRequest(QuoteRequest(Currency.USD, address = address), PaymentMethod.COD)).order
                    orders.beginPreparing(order.id, actor, "Prepared")
                    val shipment = shipping.ship(order.id, ShipOrder("Local carrier", order.number), actor)
                    shipping.change(shipment.id, ShipmentChange(ShipmentStatus.OUT_FOR_DELIVERY, "Out for delivery"), actor)
                    return order to shipment
                }

                val (delivered, first) = ship(1)
                shipping.change(first.id, ShipmentChange(ShipmentStatus.DELIVERED, "Delivered"), actor)
                assertEquals(PaymentState.COD_DUE, orders.get(delivered.id, actor, null).paymentState)
                assertEquals(PaymentState.PAID, shipping.collect(delivered.id, "receipt-1", actor).paymentState)
                shipping.collect(delivered.id, "receipt-1", actor)
                assertEquals(3, shipping.tracking(delivered.id, actor, null).events.size)

                val (uncollected, second) = ship(1)
                shipping.change(second.id, ShipmentChange(ShipmentStatus.DELIVERY_FAILED, "Client unavailable"), actor)
                shipping.change(second.id, ShipmentChange(ShipmentStatus.RETURN_TO_SENDER, "Returned", ReturnCause.CUSTOMER_UNREACHABLE), actor)
                assertEquals(PaymentState.COD_UNCOLLECTED, orders.get(uncollected.id, actor, null).paymentState)

                val (collected, parcel) = ship(2)
                shipping.collect(collected.id, "receipt-2", actor)
                shipping.change(parcel.id, ShipmentChange(ShipmentStatus.DELIVERY_FAILED, "Client refused"), actor)
                shipping.change(parcel.id, ShipmentChange(ShipmentStatus.RETURN_TO_SENDER, "Returned", ReturnCause.CUSTOMER_REFUSED), actor)
                val refundCap = jdbc.queryForObject("SELECT max_amount FROM order_refund_request WHERE order_id = ?",
                    BigDecimal::class.java, collected.id)
                assertEquals(BigDecimal("25.00"), refundCap)
                val item = collected.items.single().id
                val input = ParcelInspection(listOf(ParcelLine(item, 1, ParcelCondition.SELLABLE), ParcelLine(item, 1, ParcelCondition.DAMAGED)))
                val before = balances.get(variant)!!.onHand
                val inspection = shipping.inspect(parcel.id, "inspect-1", input, actor)
                assertEquals(inspection.id, shipping.inspect(parcel.id, "inspect-1", input, actor).id)
                assertEquals(before + 1, balances.get(variant)!!.onHand)
                assertThrows(ApiFailure::class.java) {
                    shipping.inspect(parcel.id, "different", ParcelInspection(listOf(ParcelLine(item, 1, ParcelCondition.SELLABLE))), actor)
                }

                val (carrierFault, last) = ship(1)
                shipping.collect(carrierFault.id, "receipt-3", actor)
                shipping.change(last.id, ShipmentChange(ShipmentStatus.DELIVERY_FAILED, "Carrier failed"), actor)
                shipping.change(last.id, ShipmentChange(ShipmentStatus.RETURN_TO_SENDER, "Returned", ReturnCause.CARRIER_FAULT), actor)
                assertEquals(carrierFault.totals.payable, jdbc.queryForObject(
                    "SELECT max_amount FROM order_refund_request WHERE order_id = ?", BigDecimal::class.java, carrierFault.id))
            }
        }
    }
}
