package kh.bhaddict.payments

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.security.Principal
import java.util.UUID

data class ResolvePaymentReview(val decision: ReviewResolution, @field:NotBlank @field:Size(max = 250) val reason: String)

@RestController
@RequestMapping("/api/v1")
class PaymentController(private val payments: PaymentService, private val budget: BakongBudget) {
    @GetMapping("/orders/{id}/payment")
    fun view(principal: Principal?, @PathVariable id: UUID, @RequestHeader("X-Guest-Order", required = false) guest: String?) =
        payments.view(id, principal?.name?.let(UUID::fromString), guest)

    @PostMapping("/orders/{id}/payment/renew")
    fun renew(principal: Principal?, @PathVariable id: UUID, @RequestHeader("X-Guest-Order", required = false) guest: String?) =
        payments.renew(id, principal?.name?.let(UUID::fromString), guest)

    @GetMapping("/admin/payment-reviews")
    @PreAuthorize("hasRole('ADMIN')")
    fun reviews() = payments.reviews()

    @GetMapping("/admin/bakong-budget")
    @PreAuthorize("hasRole('ADMIN')")
    fun bakongBudget(): BakongBudgetView = budget.view()

    @PostMapping("/admin/orders/{id}/payment/reconcile")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun reconcile(@PathVariable id: UUID) = payments.reconcile(id)

    @PostMapping("/admin/payment-reviews/{id}/resolve")
    @PreAuthorize("hasRole('ADMIN')")
    fun resolve(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: ResolvePaymentReview) =
        payments.resolve(id, input.decision, input.reason.trim(), UUID.fromString(principal.name))
}
