package kh.bhaddict.promotions

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

enum class DiscountKind { FIXED, PERCENT }
enum class ClaimStatus { HELD, USED, RELEASED }

@Entity
class Promotion(
    @Id var id: UUID, var name: String, @Enumerated(EnumType.STRING) var kind: DiscountKind,
    @Column(precision = 12, scale = 2) var amount: BigDecimal,
    @Column(precision = 12, scale = 2) var minimumUsd: BigDecimal,
    var startsAt: Instant, var endsAt: Instant, var active: Boolean
)

@Entity
class Coupon(
    @Id var id: UUID, var promotionId: UUID, var code: String,
    var totalLimit: Int?, var shopperLimit: Int?, var active: Boolean
)

@Entity
@Table(name = "coupon_claim")
class CouponClaim(
    @Id var orderId: UUID, var couponId: UUID, var shopperHash: String,
    @Enumerated(EnumType.STRING) var status: ClaimStatus,
    @Column(precision = 12, scale = 2) var discountUsd: BigDecimal,
    var shopperLookupVersion: Int = 1
)

interface PromotionRepository : JpaRepository<Promotion, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Promotion p where p.id = :id")
    fun lockById(id: UUID): Promotion?
}

interface CouponRepository : JpaRepository<Coupon, UUID> {
    fun findByCode(code: String): Coupon?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Coupon c where c.code = :code")
    fun lockByCode(code: String): Coupon?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Coupon c where c.id = :id")
    fun lockById(id: UUID): Coupon?
}

interface CouponClaimRepository : JpaRepository<CouponClaim, UUID> {
    @Query("select count(c) from CouponClaim c where c.couponId = :coupon and c.status in (kh.bhaddict.promotions.ClaimStatus.HELD, kh.bhaddict.promotions.ClaimStatus.USED)")
    fun countActive(coupon: UUID): Long

    @Query("select count(c) from CouponClaim c where c.couponId = :coupon and c.shopperHash = :shopper and c.status in (kh.bhaddict.promotions.ClaimStatus.HELD, kh.bhaddict.promotions.ClaimStatus.USED)")
    fun countActiveForShopper(coupon: UUID, shopper: String): Long

    @Query("select c.couponId from CouponClaim c where c.orderId = :order")
    fun couponForOrder(order: UUID): UUID?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CouponClaim c where c.orderId = :order")
    fun lockForOrder(order: UUID): CouponClaim?
}
