package kh.bhaddict.returns

import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Digits
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import kh.bhaddict.orders.Currency
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

enum class ReturnStatus { REQUESTED, APPROVED, REJECTED, INSPECTED, EXCHANGE_READY, COMPLETED }
enum class ReturnAction { APPROVE, REJECT, INSPECT_ACCEPTED, INSPECT_REJECTED, DISPATCH_EXCHANGE }

data class ReturnInput(
    val orderItemId: UUID, @field:Positive val quantity: Int, val replacementVariantId: UUID? = null,
    @field:NotBlank @field:Size(max = 250) val reason: String
)
data class ReturnDecision(
    val action: ReturnAction, @field:NotBlank @field:Size(max = 250) val note: String,
    @field:Size(max = 100) val trackingNumber: String? = null
)
data class ReturnView(
    val id: UUID, val orderId: UUID, val orderItemId: UUID, val quantity: Int, val replacementVariantId: UUID?,
    val status: ReturnStatus, val reason: String, val staffNote: String?, val trackingNumber: String?, val createdAt: Instant
)
data class RefundInput(
    val orderId: UUID, val returnId: UUID? = null,
    @field:DecimalMin("0.01") @field:Digits(integer = 14, fraction = 2) val amount: BigDecimal,
    @field:NotBlank @field:Size(max = 250) val reason: String
)
data class RefundSettlement(@field:NotBlank @field:Size(max = 100) val reference: String)
enum class RefundCaseStatus { PENDING_APPROVAL, APPROVED, SETTLED }
data class RefundView(
    val id: UUID, val orderId: UUID, val returnId: UUID?, val amount: BigDecimal, val currency: Currency,
    val reason: String, val approvedAt: Instant?, val reference: String?, val settledAt: Instant?,
    val status: RefundCaseStatus = if (settledAt == null) RefundCaseStatus.APPROVED else RefundCaseStatus.SETTLED
)
