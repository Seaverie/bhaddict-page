package kh.bhaddict.promotions

import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import tools.jackson.databind.node.ObjectNode
import java.util.UUID

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
class PromotionController(private val service: PromotionService) {
    @GetMapping("/promotions")
    fun promotions(@RequestParam(defaultValue = "0") page: Int) = service.promotions(page)

    @GetMapping("/promotions/{id}")
    fun promotion(@PathVariable id: UUID) = service.promotion(id)

    @PostMapping("/promotions")
    @ResponseStatus(HttpStatus.CREATED)
    fun createPromotion(@Valid @RequestBody input: PromotionInput) = service.savePromotion(null, input)

    @PutMapping("/promotions/{id}")
    fun updatePromotion(@PathVariable id: UUID, @Valid @RequestBody input: PromotionInput) = service.savePromotion(id, input)

    @PatchMapping("/promotions/{id}")
    fun patchPromotion(@PathVariable id: UUID, @RequestBody changes: ObjectNode) = service.patchPromotion(id, changes)

    @DeleteMapping("/promotions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun archivePromotion(@PathVariable id: UUID) = service.archivePromotion(id)

    @GetMapping("/coupons")
    fun coupons(@RequestParam(defaultValue = "0") page: Int) = service.coupons(page)

    @GetMapping("/coupons/{id}")
    fun coupon(@PathVariable id: UUID) = service.coupon(id)

    @PostMapping("/coupons")
    @ResponseStatus(HttpStatus.CREATED)
    fun createCoupon(@Valid @RequestBody input: CouponInput) = service.saveCoupon(null, input)

    @PutMapping("/coupons/{id}")
    fun updateCoupon(@PathVariable id: UUID, @Valid @RequestBody input: CouponInput) = service.saveCoupon(id, input)

    @PatchMapping("/coupons/{id}")
    fun patchCoupon(@PathVariable id: UUID, @RequestBody changes: ObjectNode) = service.patchCoupon(id, changes)

    @DeleteMapping("/coupons/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun archiveCoupon(@PathVariable id: UUID) = service.archiveCoupon(id)
}
