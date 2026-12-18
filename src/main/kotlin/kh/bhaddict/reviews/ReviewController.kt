package kh.bhaddict.reviews

import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.security.Principal
import java.util.UUID

@RestController
@RequestMapping("/api/v1")
class ReviewController(private val reviews: ReviewService) {
    @GetMapping("/products/{id}/reviews")
    fun publicReviews(@PathVariable id: UUID, @RequestParam(defaultValue = "0") page: Int) = reviews.published(id, page)

    @PostMapping("/orders/{id}/items/{itemId}/review")
    @ResponseStatus(HttpStatus.CREATED)
    fun submit(
        principal: Principal?, @PathVariable id: UUID, @PathVariable itemId: UUID,
        @RequestHeader("X-Guest-Order", required = false) guest: String?, @Valid @RequestBody input: ReviewInput
    ) = reviews.submit(id, itemId, principal?.account(), guest, input)

    @PatchMapping("/me/reviews/{id}")
    fun edit(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: ReviewInput) =
        reviews.edit(id, principal.account(), input)

    @DeleteMapping("/me/reviews/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun remove(principal: Principal, @PathVariable id: UUID) = reviews.remove(id, principal.account())

    @GetMapping("/admin/reviews")
    fun moderation(@RequestParam(defaultValue = "PENDING") state: ReviewState, @RequestParam(defaultValue = "0") page: Int) =
        reviews.moderation(state, page)

    @PostMapping("/admin/reviews/{id}/moderation")
    fun moderate(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: ReviewDecision) =
        reviews.moderate(id, principal.account(), input)

    private fun Principal.account() = UUID.fromString(name)
}
