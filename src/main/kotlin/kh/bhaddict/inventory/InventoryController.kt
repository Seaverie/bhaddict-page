package kh.bhaddict.inventory

import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import kh.bhaddict.common.ApiFailure
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.security.Principal
import java.util.UUID

data class StockAdjustment(val variantId: UUID, val delta: Int, @field:NotBlank @field:Size(max = 250) val reason: String)
data class StockThreshold(@field:Min(0) val threshold: Int)

@RestController
@RequestMapping("/api/v1/admin/inventory")
class InventoryController(private val service: InventoryService, private val repository: InventoryRepository) {
    @GetMapping
    fun balances(@RequestParam after: UUID?, @RequestParam(defaultValue = "50") limit: Int) =
        repository.list(after, validLimit(limit))

    @GetMapping("/movements")
    fun movements(
        @RequestParam variantId: UUID, @RequestParam(defaultValue = "9223372036854775807") before: Long,
        @RequestParam(defaultValue = "50") limit: Int
    ) = repository.history(variantId, before, validLimit(limit))

    @PostMapping("/adjustments")
    @PreAuthorize("hasRole('ADMIN')")
    fun adjust(principal: Principal, @Valid @RequestBody input: StockAdjustment): StockBalance {
        if (input.delta == 0) throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_STOCK_DELTA", "Stock adjustment must be nonzero.")
        return service.adjust(input.variantId, input.delta, UUID.fromString(principal.name), input.reason.trim())
    }

    @PatchMapping("/{variantId}/threshold")
    @PreAuthorize("hasRole('ADMIN')")
    fun threshold(@PathVariable variantId: UUID, @Valid @RequestBody input: StockThreshold) =
        service.setThreshold(variantId, input.threshold)

    private fun validLimit(limit: Int): Int {
        if (limit !in 1..100) throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Invalid result limit.")
        return limit
    }
}
