package kh.bhaddict.cart

import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.security.Principal
import java.util.UUID

@RestController
@RequestMapping("/api/v1")
class CartController(private val carts: CartService) {
    @GetMapping("/cart")
    fun cart(principal: Principal?, @RequestHeader("X-Guest-Cart", required = false) token: String?) =
        carts.view(principal.accountId(), token)

    @PutMapping("/cart/items/{variantId}")
    fun put(
        principal: Principal?, @RequestHeader("X-Guest-Cart", required = false) token: String?,
        @PathVariable variantId: UUID, @Valid @RequestBody input: CartQuantity
    ) = carts.put(principal.accountId(), token, variantId, input.quantity)

    @DeleteMapping("/cart/items/{variantId}")
    fun remove(
        principal: Principal?, @RequestHeader("X-Guest-Cart", required = false) token: String?,
        @PathVariable variantId: UUID
    ) = carts.remove(principal.accountId(), token, variantId)

    @GetMapping("/me/wishlist")
    fun wishlist(principal: Principal) = carts.wishlist(UUID.fromString(principal.name))

    @PutMapping("/me/wishlist/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun addWish(principal: Principal, @PathVariable productId: UUID) = carts.addWish(UUID.fromString(principal.name), productId)

    @DeleteMapping("/me/wishlist/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun removeWish(principal: Principal, @PathVariable productId: UUID) = carts.removeWish(UUID.fromString(principal.name), productId)

    private fun Principal?.accountId() = this?.name?.let(UUID::fromString)
}
