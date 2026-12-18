package kh.bhaddict.payments

import kh.bhaddict.orders.StoreOrder
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Component
class PaymentIssuer(private val provider: PaymentProvider, private val payments: PaymentRepository) {
    @Transactional(propagation = Propagation.MANDATORY)
    fun requestFinalCheck(orderId: java.util.UUID, now: java.time.Instant) {
        payments.requestFinalCheck(orderId, now)
    }
    @Transactional(propagation = Propagation.MANDATORY)
    fun issue(order: StoreOrder) {
        val expiry = checkNotNull(order.paymentExpiresAt)
        val result = provider.issue(QrRequest(order.number, order.payable, order.currency, expiry))
        payments.create(order.id, result, expiry, order.createdAt)
    }
}
