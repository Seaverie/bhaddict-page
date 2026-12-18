package kh.bhaddict.returns

import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.security.Principal
import java.util.UUID

@RestController
@RequestMapping("/api/v1")
class ReturnsController(private val returns: ReturnsService, private val refunds: RefundService) {
    @PostMapping("/orders/{id}/returns")
    @ResponseStatus(HttpStatus.CREATED)
    fun request(
        principal: Principal?, @PathVariable id: UUID,
        @RequestHeader("X-Guest-Order", required = false) guest: String?, @Valid @RequestBody input: ReturnInput
    ) = returns.request(id, principal?.accountId(), guest, input)

    @GetMapping("/orders/{id}/returns")
    fun list(principal: Principal?, @PathVariable id: UUID, @RequestHeader("X-Guest-Order", required = false) guest: String?) =
        returns.customerList(id, principal?.accountId(), guest)

    @GetMapping("/returns/{id}")
    fun get(principal: Principal?, @PathVariable id: UUID, @RequestHeader("X-Guest-Order", required = false) guest: String?) =
        returns.customerGet(id, principal?.accountId(), guest)

    @GetMapping("/admin/returns")
    fun staffList(@RequestParam(defaultValue = "0") page: Int) = returns.staffList(page)

    @PostMapping("/admin/returns/{id}/transitions")
    fun decide(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: ReturnDecision) =
        returns.decide(id, input, principal.accountId())

    @GetMapping("/admin/refunds")
    @PreAuthorize("hasRole('ADMIN')")
    fun refunds(@RequestParam(defaultValue = "0") page: Int) = refunds.list(page)

    @PostMapping("/admin/refunds")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    fun approve(principal: Principal, @RequestHeader("Idempotency-Key") key: String, @Valid @RequestBody input: RefundInput) =
        refunds.approve(key, input, principal.accountId())

    @PostMapping("/admin/refunds/{id}/settle")
    @PreAuthorize("hasRole('ADMIN')")
    fun settle(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: RefundSettlement) =
        refunds.settle(id, input.reference.trim(), principal.accountId())

    private fun Principal.accountId() = UUID.fromString(name)
}
