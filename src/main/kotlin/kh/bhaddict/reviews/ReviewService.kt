package kh.bhaddict.reviews

import jakarta.persistence.*
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import kh.bhaddict.catalog.PageResponse
import kh.bhaddict.catalog.ProductRepository
import kh.bhaddict.catalog.VariantRepository
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.orders.*
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.util.UUID

enum class ReviewState { PENDING, PUBLISHED, REJECTED, REMOVED }
enum class ModerationDecision { PUBLISH, REJECT }

@Entity
@Table(name = "review")
class ProductReview(
    @Id var id: UUID, var orderItemId: UUID, var orderId: UUID, var productId: UUID,
    var rating: Int, @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class) var body: String,
    @Enumerated(EnumType.STRING) var state: ReviewState,
    var createdAt: Instant, var updatedAt: Instant, var moderatorId: UUID? = null, var moderationNote: String? = null
)

interface ReviewRepository : JpaRepository<ProductReview, UUID> {
    fun existsByOrderItemId(id: UUID): Boolean
    fun findByProductIdAndState(id: UUID, state: ReviewState, pageable: Pageable): Page<ProductReview>
    fun findByState(state: ReviewState, pageable: Pageable): Page<ProductReview>

    @Query("select r.orderId from ProductReview r where r.id = :id")
    fun orderFor(id: UUID): UUID?
}

data class ReviewInput(@field:Min(1) @field:Max(5) val rating: Int, @field:NotBlank @field:Size(max = 2000) val body: String)
data class ReviewDecision(val decision: ModerationDecision, @field:NotBlank @field:Size(max = 250) val note: String)
data class ReviewView(val id: UUID, val productId: UUID, val rating: Int, val body: String, val verifiedBuyer: Boolean, val createdAt: Instant)
data class ReviewModerationView(val review: ReviewView, val state: ReviewState, val moderationNote: String?)

@Service
class ReviewService(
    private val reviews: ReviewRepository, private val orders: OrderService, private val items: OrderItemRepository,
    private val variants: VariantRepository, private val products: ProductRepository, private val clock: Clock
) {
    @Transactional
    fun submit(orderId: UUID, itemId: UUID, account: UUID?, guest: String?, input: ReviewInput): ReviewModerationView {
        val order = orders.lock(orderId)
        orders.checkOwnership(order, account, guest)
        if (order.status != OrderStatus.DELIVERED || order.paymentState !in VERIFIED_STATES) {
            throw ApiFailure(HttpStatus.FORBIDDEN, "VERIFIED_PURCHASE_REQUIRED", "A delivered and paid purchase is required.")
        }
        val item = items.findById(itemId).orElseThrow { missing() }.takeIf { it.orderId == order.id } ?: throw missing()
        if (reviews.existsByOrderItemId(item.id)) throw conflict()
        val variant = variants.findById(item.variantId).orElseThrow { missing() }
        val now = clock.instant()
        return reviews.save(ProductReview(UUID.randomUUID(), item.id, order.id, variant.productId, input.rating,
            input.body.trim(), ReviewState.PENDING, now, now)).moderation()
    }

    @Transactional
    fun edit(id: UUID, account: UUID, input: ReviewInput): ReviewModerationView {
        val order = orders.lock(reviews.orderFor(id) ?: throw missing())
        orders.checkOwnership(order, account, null)
        val review = reviews.findById(id).orElseThrow { missing() }
        if (review.state == ReviewState.REMOVED) throw conflict()
        review.rating = input.rating
        review.body = input.body.trim()
        review.updatedAt = clock.instant()
        review.state = ReviewState.PENDING
        review.moderatorId = null
        review.moderationNote = null
        return review.moderation()
    }

    @Transactional
    fun remove(id: UUID, account: UUID) {
        val order = orders.lock(reviews.orderFor(id) ?: throw missing())
        orders.checkOwnership(order, account, null)
        val review = reviews.findById(id).orElseThrow { missing() }
        review.state = ReviewState.REMOVED
        review.updatedAt = clock.instant()
    }

    @Transactional
    fun moderate(id: UUID, operator: UUID, input: ReviewDecision): ReviewModerationView {
        orders.lock(reviews.orderFor(id) ?: throw missing())
        val review = reviews.findById(id).orElseThrow { missing() }
        if (review.state == ReviewState.REMOVED) throw conflict()
        review.state = if (input.decision == ModerationDecision.PUBLISH) ReviewState.PUBLISHED else ReviewState.REJECTED
        review.moderatorId = operator
        review.moderationNote = input.note.trim()
        review.updatedAt = clock.instant()
        return review.moderation()
    }

    @Transactional(readOnly = true)
    fun published(product: UUID, page: Int): PageResponse<ReviewView> {
        if (products.findById(product).orElse(null)?.active != true) throw missing()
        val result = reviews.findByProductIdAndState(product, ReviewState.PUBLISHED, pageable(page))
        return PageResponse(result.content.map { it.publicView() }, page, result.size, result.totalElements)
    }

    @Transactional(readOnly = true)
    fun moderation(state: ReviewState, page: Int): PageResponse<ReviewModerationView> {
        val result = reviews.findByState(state, pageable(page))
        return PageResponse(result.content.map { it.moderation() }, page, result.size, result.totalElements)
    }

    private fun ProductReview.publicView() = ReviewView(id, productId, rating, body, true, createdAt)
    private fun ProductReview.moderation() = ReviewModerationView(publicView(), state, moderationNote)
    private fun pageable(page: Int): Pageable {
        if (page !in 0..10000) throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Invalid page.")
        return PageRequest.of(page, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")))
    }

    private fun missing() = ApiFailure(HttpStatus.NOT_FOUND, "REVIEW_NOT_FOUND", "The review or purchased item was not found.")
    private fun conflict() = ApiFailure(HttpStatus.CONFLICT, "REVIEW_CONFLICT", "The review cannot be created or changed.")

    private companion object {
        val VERIFIED_STATES = setOf(PaymentState.PAID, PaymentState.REFUND_PENDING, PaymentState.PARTIALLY_REFUNDED, PaymentState.REFUNDED)
    }
}
