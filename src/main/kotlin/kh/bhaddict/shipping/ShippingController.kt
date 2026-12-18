package kh.bhaddict.shipping

import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.security.Principal
import java.util.UUID

@RestController
@RequestMapping("/api/v1")
class ShippingController(private val shipping: ShippingService) {
    @GetMapping("/admin/shipments/{id}")
    fun shipment(@PathVariable id: UUID) = shipping.details(id)

    @PatchMapping("/admin/shipments/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    fun updateShipment(@PathVariable id: UUID, @Valid @RequestBody input: ShipOrder) = shipping.updateTracking(id, input)

    @PostMapping("/admin/orders/{id}/shipments")
    @ResponseStatus(HttpStatus.CREATED)
    fun ship(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: ShipOrder) =
        shipping.ship(id, input, principal.account())

    @PostMapping("/admin/shipments/{id}/events")
    fun event(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: ShipmentChange) =
        shipping.change(id, input, principal.account())

    @PostMapping("/admin/orders/{id}/cod-collection")
    fun collect(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: CashCollection) =
        shipping.collect(id, input.reference.trim(), principal.account())

    @PostMapping("/admin/shipments/{id}/return-inspections")
    fun inspect(
        principal: Principal, @PathVariable id: UUID, @RequestHeader("Idempotency-Key") key: String,
        @Valid @RequestBody input: ParcelInspection
    ) = shipping.inspect(id, key, input, principal.account())

    @GetMapping("/orders/{id}/tracking")
    fun tracking(principal: Principal?, @PathVariable id: UUID, @RequestHeader("X-Guest-Order", required = false) guest: String?) =
        shipping.tracking(id, principal?.account(), guest)

    private fun Principal.account() = UUID.fromString(name)
}
