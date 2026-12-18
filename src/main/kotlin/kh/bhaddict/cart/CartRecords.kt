package kh.bhaddict.cart

import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.LockModeType
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "shopping_cart")
class ShoppingCart(@Id var id: UUID, var accountId: UUID?, var guestHash: String?, var createdAt: Instant)

@Entity
@Table(name = "shopping_cart_item")
class ShoppingCartItem(@Id var id: UUID, var cartId: UUID, var variantId: UUID, var quantity: Int)

@Entity
@Table(name = "wishlist_item")
class WishlistItem(@Id var id: UUID, var accountId: UUID, var productId: UUID, var createdAt: Instant)

interface CartRepository : JpaRepository<ShoppingCart, UUID> {
    fun findByAccountId(accountId: UUID): ShoppingCart?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findByGuestHash(guestHash: String): ShoppingCart?
}

interface CartItemRepository : JpaRepository<ShoppingCartItem, UUID> {
    fun findByCartIdOrderByVariantId(cartId: UUID): List<ShoppingCartItem>
    fun findByCartIdAndVariantId(cartId: UUID, variantId: UUID): ShoppingCartItem?
}

interface WishlistRepository : JpaRepository<WishlistItem, UUID> {
    fun findByAccountIdOrderByCreatedAtAscIdAsc(accountId: UUID): List<WishlistItem>
    fun findByAccountIdAndProductId(accountId: UUID, productId: UUID): WishlistItem?
}
