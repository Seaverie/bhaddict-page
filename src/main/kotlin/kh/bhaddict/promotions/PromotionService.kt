package kh.bhaddict.promotions

import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Digits
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.common.AdminPatch
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.node.ObjectNode
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.Instant
import java.util.Locale
import java.util.UUID

data class PromotionInput(
    @field:NotBlank @field:Size(max = 120) val name: String,
    val kind: DiscountKind,
    @field:DecimalMin("0.01") @field:Digits(integer = 10, fraction = 2) val amount: BigDecimal,
    @field:DecimalMin("0") @field:Digits(integer = 10, fraction = 2) val minimumUsd: BigDecimal,
    val startsAt: Instant, val endsAt: Instant, val active: Boolean = true
)
data class CouponInput(
    val promotionId: UUID, @field:Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]{0,39}") val code: String,
    @field:Min(1) val totalLimit: Int? = null, @field:Min(1) val shopperLimit: Int? = null, val active: Boolean = true
)
data class PromotionResponse(
    val id: UUID, val name: String, val kind: DiscountKind, val amount: BigDecimal,
    val minimumUsd: BigDecimal, val startsAt: Instant, val endsAt: Instant, val active: Boolean
)
data class CouponResponse(val id: UUID, val promotionId: UUID, val code: String, val totalLimit: Int?, val shopperLimit: Int?, val active: Boolean)

@Service
class PromotionService(
    private val promotions: PromotionRepository, private val coupons: CouponRepository,
    private val claims: CouponClaimRepository, private val clock: Clock, private val patch: AdminPatch
) {
    @Transactional
    fun patchPromotion(id: UUID, changes: ObjectNode): PromotionResponse {
        val row = promotions.lockById(id) ?: throw missing()
        return savePromotion(id, patch.apply(
            PromotionInput(row.name, row.kind, row.amount, row.minimumUsd, row.startsAt, row.endsAt, row.active), changes
        ))
    }

    @Transactional
    fun patchCoupon(id: UUID, changes: ObjectNode): CouponResponse {
        val row = coupons.lockById(id) ?: throw missing()
        return saveCoupon(id, patch.apply(
            CouponInput(row.promotionId, row.code, row.totalLimit, row.shopperLimit, row.active),
            changes, setOf("totalLimit", "shopperLimit")
        ))
    }
    @Transactional(readOnly = true)
    fun promotions(page: Int) = promotions.findAll(pageable(page)).content.map { it.response() }

    @Transactional(readOnly = true)
    fun coupons(page: Int) = coupons.findAll(pageable(page)).content.map { it.response() }

    @Transactional(readOnly = true)
    fun promotion(id: UUID) = promotions.findById(id).orElseThrow { missing() }.response()

    @Transactional(readOnly = true)
    fun coupon(id: UUID) = coupons.findById(id).orElseThrow { missing() }.response()

    @Transactional
    fun savePromotion(id: UUID?, input: PromotionInput): PromotionResponse {
        if (!input.endsAt.isAfter(input.startsAt) || input.kind == DiscountKind.PERCENT && input.amount > BigDecimal("100")) {
            throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_PROMOTION", "Check the discount and the promotion dates.")
        }
        val promotion = id?.let { promotions.lockById(it) ?: throw missing() }
            ?: Promotion(UUID.randomUUID(), input.name, input.kind, input.amount, input.minimumUsd, input.startsAt, input.endsAt, input.active)
        promotion.name = input.name.trim()
        promotion.kind = input.kind
        promotion.amount = input.amount
        promotion.minimumUsd = input.minimumUsd
        promotion.startsAt = input.startsAt
        promotion.endsAt = input.endsAt
        promotion.active = input.active
        return promotions.save(promotion).response()
    }

    @Transactional
    fun saveCoupon(id: UUID?, input: CouponInput): CouponResponse {
        if (!promotions.existsById(input.promotionId)) throw missing()
        val coupon = id?.let { coupons.lockById(it) ?: throw missing() }
            ?: Coupon(UUID.randomUUID(), input.promotionId, normalize(input.code), input.totalLimit, input.shopperLimit, input.active)
        coupon.promotionId = input.promotionId
        coupon.code = normalize(input.code)
        coupon.totalLimit = input.totalLimit
        coupon.shopperLimit = input.shopperLimit
        coupon.active = input.active
        return try {
            coupons.saveAndFlush(coupon).response()
        } catch (_: DataIntegrityViolationException) {
            throw ApiFailure(HttpStatus.CONFLICT, "COUPON_CODE_IN_USE", "This coupon code already exists.")
        }
    }

    @Transactional
    fun archivePromotion(id: UUID) { (promotions.lockById(id) ?: throw missing()).active = false }

    @Transactional
    fun archiveCoupon(id: UUID) { (coupons.lockById(id) ?: throw missing()).active = false }

    @Transactional(readOnly = true)
    fun quote(code: String?, shopperHash: String?, subtotalUsd: BigDecimal): BigDecimal {
        if (code.isNullOrBlank()) return BigDecimal("0.00")
        val coupon = coupons.findByCode(normalize(code)) ?: throw unavailable()
        val promotion = promotions.findById(coupon.promotionId).orElseThrow { unavailable() }
        return discount(coupon, promotion, shopperHash, subtotalUsd)
    }

    @Transactional
    fun claim(orderId: UUID, code: String?, shopperHash: String, subtotalUsd: BigDecimal): BigDecimal {
        if (code.isNullOrBlank()) return BigDecimal("0.00")
        val coupon = coupons.lockByCode(normalize(code)) ?: throw unavailable()
        val previous = claims.lockForOrder(orderId)
        if (previous != null) {
            if (previous.couponId != coupon.id || previous.shopperHash != shopperHash || previous.status == ClaimStatus.RELEASED) throw unavailable()
            return previous.discountUsd
        }
        val promotion = promotions.lockById(coupon.promotionId) ?: throw unavailable()
        val discount = discount(coupon, promotion, shopperHash, subtotalUsd)
        claims.saveAndFlush(CouponClaim(orderId, coupon.id, shopperHash, ClaimStatus.HELD, discount))
        return discount
    }

    @Transactional
    fun consume(order: UUID) = updateClaim(order, ClaimStatus.USED)

    @Transactional
    fun release(order: UUID) = updateClaim(order, ClaimStatus.RELEASED)

    @Transactional
    fun reinstate(order: UUID) = restoreClaim(order, ClaimStatus.USED)

    @Transactional
    fun rehold(order: UUID) = restoreClaim(order, ClaimStatus.HELD)

    private fun restoreClaim(order: UUID, status: ClaimStatus) {
        val couponId = claims.couponForOrder(order) ?: return
        val coupon = coupons.lockById(couponId) ?: throw unavailable()
        val claim = claims.lockForOrder(order) ?: throw unavailable()
        if (claim.status == ClaimStatus.RELEASED &&
            (coupon.totalLimit?.let { claims.countActive(coupon.id) >= it } == true ||
                coupon.shopperLimit?.let { claims.countActiveForShopper(coupon.id, claim.shopperHash) >= it } == true)
        ) throw unavailable()
        claim.status = status
    }

    private fun updateClaim(order: UUID, target: ClaimStatus) {
        val coupon = claims.couponForOrder(order) ?: return
        coupons.lockById(coupon) ?: throw unavailable()
        val claim = claims.lockForOrder(order) ?: throw unavailable()
        if (claim.status == target) return
        if (claim.status == ClaimStatus.RELEASED) throw unavailable()
        claim.status = target
    }

    private fun discount(coupon: Coupon, promotion: Promotion, shopper: String?, subtotal: BigDecimal): BigDecimal {
        val now = clock.instant()
        if (!coupon.active || !promotion.active || now.isBefore(promotion.startsAt) ||
            !now.isBefore(promotion.endsAt) || subtotal < promotion.minimumUsd
        ) throw unavailable()
        if (coupon.totalLimit?.let { claims.countActive(coupon.id) >= it } == true ||
            shopper != null && coupon.shopperLimit?.let { claims.countActiveForShopper(coupon.id, shopper) >= it } == true
        ) throw unavailable()
        val amount = when (promotion.kind) {
            DiscountKind.FIXED -> promotion.amount
            DiscountKind.PERCENT -> subtotal.multiply(promotion.amount).movePointLeft(2)
        }
        return amount.min(subtotal).setScale(2, RoundingMode.HALF_UP)
    }

    private fun pageable(page: Int): PageRequest {
        if (page !in 0..10_000) throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Invalid page.")
        return PageRequest.of(page, 50, Sort.by("id"))
    }

    private fun normalize(code: String) = code.trim().uppercase(Locale.ROOT)
    private fun Promotion.response() = PromotionResponse(id, name, kind, amount, minimumUsd, startsAt, endsAt, active)
    private fun Coupon.response() = CouponResponse(id, promotionId, code, totalLimit, shopperLimit, active)
    private fun unavailable() = ApiFailure(HttpStatus.CONFLICT, "COUPON_UNAVAILABLE", "This coupon cannot be applied.")
    private fun missing() = ApiFailure(HttpStatus.NOT_FOUND, "PROMOTION_NOT_FOUND", "The requested promotion or coupon was not found.")
}
