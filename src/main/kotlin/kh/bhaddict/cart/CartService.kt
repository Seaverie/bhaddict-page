package kh.bhaddict.cart

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import kh.bhaddict.auth.AccountRepository
import kh.bhaddict.auth.AuthTokens
import kh.bhaddict.catalog.ProductRepository
import kh.bhaddict.catalog.VariantRepository
import kh.bhaddict.common.ApiFailure
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Clock
import java.util.UUID

data class CartQuantity(@field:Min(1) @field:Max(99) val quantity: Int)
data class CartLine(
    val variantId: UUID, val sku: String, val productId: UUID, val quantity: Int, val priceUsd: BigDecimal, val available: Boolean
)
data class CartResponse(val guestCartToken: String?, val items: List<CartLine>)
data class MergeIssue(val variantId: UUID, val code: String, val requestedQuantity: Int, val savedQuantity: Int)
data class WishlistResponse(val productId: UUID, val slug: String, val nameEn: String, val nameKm: String)

@Service
class CartService(
    private val carts: CartRepository,
    private val items: CartItemRepository,
    private val wishlists: WishlistRepository,
    private val accounts: AccountRepository,
    private val variants: VariantRepository,
    private val products: ProductRepository,
    private val tokens: AuthTokens,
    private val clock: Clock
) {
    @Transactional
    fun view(accountId: UUID?, token: String?): CartResponse {
        val resolved = resolve(accountId, token)
        return response(resolved)
    }

    @Transactional
    fun put(accountId: UUID?, token: String?, variantId: UUID, quantity: Int): CartResponse {
        val resolved = resolve(accountId, token)
        val variant = variants.findById(variantId).orElseThrow { unavailable() }
        if (!variant.active || products.findById(variant.productId).orElse(null)?.active != true) throw unavailable()
        val existing = items.findByCartIdAndVariantId(resolved.cart.id, variantId)
        if (existing == null) {
            items.save(ShoppingCartItem(UUID.randomUUID(), resolved.cart.id, variantId, quantity))
        } else {
            existing.quantity = quantity
        }
        return response(resolved)
    }

    @Transactional
    fun remove(accountId: UUID?, token: String?, variantId: UUID): CartResponse {
        val resolved = resolve(accountId, token)
        items.findByCartIdAndVariantId(resolved.cart.id, variantId)?.let(items::delete)
        return response(resolved)
    }

    @Transactional(propagation = Propagation.MANDATORY)
    fun clearAfterCheckout(accountId: UUID?, token: String?) {
        val cart = resolve(accountId, token).cart
        items.deleteAll(items.findByCartIdOrderByVariantId(cart.id))
    }

    @Transactional(propagation = Propagation.MANDATORY)
    fun mergeAtLogin(accountId: UUID, rawToken: String): List<MergeIssue> {
        val source = carts.findByGuestHash(tokens.hash(rawToken)) ?: return emptyList()
        val target = accountCart(accountId)
        val merged = items.findByCartIdOrderByVariantId(target.id).associateBy { it.variantId }
        val issues = mutableListOf<MergeIssue>()
        for (guest in items.findByCartIdOrderByVariantId(source.id)) {
            val prior = merged[guest.variantId]
            val requested = (prior?.quantity ?: 0) + guest.quantity
            val quantity = requested.coerceAtMost(99)
            val variant = variants.findById(guest.variantId).orElseThrow { unavailable() }
            if (!variant.active || products.findById(variant.productId).orElse(null)?.active != true) {
                issues += MergeIssue(guest.variantId, "VARIANT_UNAVAILABLE", requested, prior?.quantity ?: 0)
                continue
            }
            if (quantity < requested) issues += MergeIssue(guest.variantId, "QUANTITY_LIMIT", requested, quantity)
            if (prior == null) items.save(ShoppingCartItem(UUID.randomUUID(), target.id, guest.variantId, quantity))
            else prior.quantity = quantity
        }
        carts.delete(source)
        return issues
    }

    @Transactional(readOnly = true)
    fun wishlist(accountId: UUID): List<WishlistResponse> {
        val saved = wishlists.findByAccountIdOrderByCreatedAtAscIdAsc(accountId)
        val result = products.findAllById(saved.map { it.productId }).filter { it.active }.associateBy { it.id }
        return saved.mapNotNull { item ->
            result[item.productId]?.let { WishlistResponse(it.id, it.slug, it.nameEn, it.nameKm) }
        }
    }

    @Transactional
    fun addWish(accountId: UUID, productId: UUID) {
        accounts.lockById(accountId) ?: throw missingCart()
        if (products.findById(productId).orElse(null)?.active != true) throw unavailable()
        if (wishlists.findByAccountIdAndProductId(accountId, productId) == null) {
            wishlists.save(WishlistItem(UUID.randomUUID(), accountId, productId, clock.instant()))
        }
    }

    @Transactional
    fun removeWish(accountId: UUID, productId: UUID) {
        accounts.lockById(accountId) ?: throw missingCart()
        wishlists.findByAccountIdAndProductId(accountId, productId)?.let(wishlists::delete)
    }

    private data class Resolved(val cart: ShoppingCart, val newToken: String?)

    private fun resolve(accountId: UUID?, token: String?): Resolved {
        if (accountId != null) {
            accounts.lockById(accountId) ?: throw missingCart()
            return Resolved(accountCart(accountId), null)
        }
        if (token != null) {
            if (!TOKEN.matches(token)) throw missingCart()
            return Resolved(carts.findByGuestHash(tokens.hash(token)) ?: throw missingCart(), null)
        }
        val raw = tokens.opaque()
        return Resolved(carts.save(ShoppingCart(UUID.randomUUID(), null, tokens.hash(raw), clock.instant())), raw)
    }

    private fun accountCart(account: UUID) = carts.findByAccountId(account)
        ?: carts.save(ShoppingCart(UUID.randomUUID(), account, null, clock.instant()))

    private fun response(resolved: Resolved): CartResponse {
        val lines = items.findByCartIdOrderByVariantId(resolved.cart.id)
        val models = variants.findAllById(lines.map { it.variantId }).associateBy { it.id }
        val activeProducts = products.findAllById(models.values.map { it.productId }).filter { it.active }.map { it.id }.toSet()
        return CartResponse(resolved.newToken, lines.map {
            val variant = models.getValue(it.variantId)
            CartLine(variant.id, variant.sku, variant.productId, it.quantity, variant.priceUsd,
                variant.active && variant.productId in activeProducts)
        })
    }

    private fun missingCart() = ApiFailure(HttpStatus.NOT_FOUND, "CART_NOT_FOUND", "The cart was not found.")
    private fun unavailable() = ApiFailure(HttpStatus.CONFLICT, "CATALOG_ITEM_UNAVAILABLE", "The catalog item is unavailable.")

    private companion object { val TOKEN = Regex("[A-Za-z0-9_-]{43}") }
}
