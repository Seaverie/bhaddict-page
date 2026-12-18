package kh.bhaddict

import kh.bhaddict.auth.*
import kh.bhaddict.cart.CartService
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.orders.*
import kh.bhaddict.users.AddressRequest
import kh.bhaddict.users.UserService
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class PhoneTrustTest {
    @TempDir lateinit var directory: Path

    @Test
    fun `verified phones survive checkout while new phones and new owners require proof`() {
        val url = "jdbc:sqlite:${directory.resolve("trust.sqlite")}?foreign_keys=on&transaction_mode=IMMEDIATE&busy_timeout=10000"
        authTestApp(url, "", "", "--spring.profiles.active=dev,test",
            "--bhaddict.checkout.phone-orders-per-hour=2").use { app ->
            val auth = app.getBean(AuthService::class.java)
            val delivery = app.getBean(AuthTestDelivery::class.java)
            val carts = app.getBean(CartService::class.java)
            val orders = app.getBean(OrderService::class.java)
            val users = app.getBean(UserService::class.java)
            val clock = app.getBean(AdjustableClock::class.java)
            val first = "+85512345678"
            val second = "+85512345679"
            val variant = UUID.fromString("b0030000-0000-4000-8000-000000000001")
            val province = users.locations(null).single { it.code == "12" }.id
            val district = users.locations(province).single { it.code == "1201" }.id
            val commune = users.locations(district).single { it.code == "120101" }.id
            fun quote(phone: String) = QuoteRequest(Currency.USD,
                address = AddressRequest(province, district, commune, "Test buyer", phone, "Test street"))
            fun register(name: String) = auth.register(Credentials("$name@example.invalid", "strong buyer password")).id
            fun verify(phone: String, account: UUID? = null, session: String? = null): PhoneVerifiedResponse {
                val challenge = auth.requestPhone(PhoneRequest(phone, session), account)
                return auth.verifyPhone(PhoneVerifyRequest(challenge.challengeId, delivery.codes.getValue(phone), session), account)
            }
            fun place(account: UUID?, cart: String?, phone: String, credential: String? = null, proof: String? = null) =
                orders.place(account, cart, UUID.randomUUID().toString(),
                    PlaceOrderRequest(quote(phone), PaymentMethod.COD, proof), credential)
            fun needsProof(action: () -> Unit) {
                assertEquals("PHONE_PROOF_REQUIRED", assertThrows(ApiFailure::class.java, action).code)
            }
            fun guestCart() = checkNotNull(carts.put(null, null, variant, 1).guestCartToken)

            val buyer = register("buyer")
            carts.put(buyer, null, variant, 1)
            needsProof { place(buyer, null, first) }
            val oldProof = verify(first, buyer).checkoutProof
            place(buyer, null, first)
            carts.put(buyer, null, variant, 1)
            assertTrue(orders.quote(buyer, null, quote("012345678")).phoneVerified)
            place(buyer, null, "012345678")
            carts.put(buyer, null, variant, 1)
            needsProof { place(buyer, null, first) }
            val freshProof = verify(first, buyer).checkoutProof
            place(buyer, null, first, proof = freshProof)
            carts.put(buyer, null, variant, 1)
            assertThrows(ApiFailure::class.java) { place(buyer, null, first, proof = freshProof) }
            needsProof { place(buyer, null, second, proof = oldProof) }
            verify(second, buyer)
            assertFalse(orders.quote(buyer, null, quote(first)).phoneVerified)
            place(buyer, null, second)
            val newOwner = register("new-owner")
            verify(second, newOwner)
            carts.put(buyer, null, variant, 1)
            needsProof { place(buyer, null, second) }
            carts.put(newOwner, null, variant, 1)
            assertTrue(orders.quote(newOwner, null, quote(second)).phoneVerified)

            clock.advance(Duration.ofHours(1))
            val original = guestCart()
            needsProof { place(null, original, first) }
            val credential = checkNotNull(verify(first, session = original).guestCredential)
            needsProof { place(null, original, second, credential) }
            val parallelCart = guestCart()
            Executors.newFixedThreadPool(2).use { executor ->
                val results = executor.invokeAll(listOf(original, parallelCart).map { cart ->
                    Callable { place(null, cart, first, credential).order.id }
                })
                val ids = results.map { it.get() }
                assertEquals(2, ids.toSet().size)
                val recoverySession = "A".repeat(43)
                val recovered = verify(first, session = recoverySession)
                orders.recoverGuestOrder(ids.first(), GuestOrderRecovery(recoverySession, checkNotNull(recovered.checkoutProof)))
                val cart = guestCart()
                assertFalse(orders.quote(null, cart, quote(first), credential).phoneVerified)
                val expiring = checkNotNull(verify(first, session = cart).guestCredential)
                clock.advance(Duration.ofDays(91))
                needsProof { place(null, cart, first, expiring) }
            }
        }
    }
}
