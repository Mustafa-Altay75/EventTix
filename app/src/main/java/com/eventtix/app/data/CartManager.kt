package com.eventtix.app.data

import com.eventtix.app.model.CartItem
import com.eventtix.app.model.Event

object CartManager {

    sealed class AddResult {
        data class Success(val totalQuantityInCart: Int) : AddResult()
        data object OutOfStock : AddResult()
        data class ExceedsStock(val remainingAddable: Int, val maxStock: Int) : AddResult()
    }

    private val items = mutableListOf<CartItem>()

    fun getItems(): List<CartItem> = items.map { it.copy(seats = it.seats.toList()) }

    fun getQuantityInCart(eventId: String, tier: String = Event.TIER_STANDARD): Int {
        return items.firstOrNull { it.eventId == eventId && it.tier == tier }?.quantity ?: 0
    }

    fun getSelectedSeatsInCart(eventId: String): Set<String> {
        return items
            .filter { it.eventId == eventId }
            .flatMap { it.seats }
            .toSet()
    }

    fun addToCart(
        event: Event,
        quantity: Int,
        tier: String = Event.TIER_STANDARD,
        selectedSeats: List<String> = emptyList()
    ): AddResult {
        val tierStock = event.stockForTier(tier)
        val tierPrice = event.priceForTier(tier)

        if (tierStock <= 0 || !event.available) {
            return AddResult.OutOfStock
        }

        val cleanedSeats = selectedSeats.distinct().sorted()
        val effectiveQty = if (cleanedSeats.isNotEmpty()) cleanedSeats.size else quantity

        if (effectiveQty <= 0) {
            return AddResult.ExceedsStock(remainingAddable = tierStock, maxStock = tierStock)
        }

        val existingIndex = items.indexOfFirst { it.eventId == event.eventId && it.tier == tier }
        return if (existingIndex >= 0) {
            val existing = items[existingIndex]
            val mergedSeats = (existing.seats + cleanedSeats).distinct().sorted()
            val newTotal = if (cleanedSeats.isNotEmpty()) {
                maxOf(existing.quantity + cleanedSeats.count { it !in existing.seats }, mergedSeats.size)
            } else {
                existing.quantity + effectiveQty
            }

            if (newTotal > tierStock) {
                val remaining = (tierStock - existing.quantity).coerceAtLeast(0)
                AddResult.ExceedsStock(remainingAddable = remaining, maxStock = tierStock)
            } else {
                items[existingIndex] = existing.copy(
                    title = event.title,
                    category = event.category,
                    price = tierPrice,
                    imageUrl = event.imageUrl,
                    quantity = newTotal,
                    maxStock = tierStock,
                    seats = mergedSeats,
                    eventDate = event.eventDate,
                    venueName = event.venueName
                )
                AddResult.Success(newTotal)
            }
        } else {
            if (effectiveQty > tierStock) {
                AddResult.ExceedsStock(remainingAddable = tierStock, maxStock = tierStock)
            } else {
                items.add(
                    CartItem(
                        eventId = event.eventId,
                        title = event.title,
                        category = event.category,
                        tier = tier,
                        price = tierPrice,
                        imageUrl = event.imageUrl,
                        quantity = effectiveQty,
                        maxStock = tierStock,
                        seats = cleanedSeats,
                        eventDate = event.eventDate,
                        venueName = event.venueName
                    )
                )
                AddResult.Success(effectiveQty)
            }
        }
    }

    fun increaseQuantity(eventId: String, tier: String): Boolean {
        val index = items.indexOfFirst { it.eventId == eventId && it.tier == tier }
        if (index < 0) return false
        val item = items[index]
        if (item.quantity >= item.maxStock) return false
        items[index] = item.copy(quantity = item.quantity + 1)
        return true
    }

    fun decreaseQuantity(eventId: String, tier: String) {
        val index = items.indexOfFirst { it.eventId == eventId && it.tier == tier }
        if (index < 0) return
        val item = items[index]
        if (item.quantity > 1) {
            val updatedSeats = if (item.seats.size >= item.quantity) {
                item.seats.dropLast(1)
            } else {
                item.seats
            }
            items[index] = item.copy(quantity = item.quantity - 1, seats = updatedSeats)
        } else {
            items.removeAt(index)
        }
    }

    fun removeItem(eventId: String, tier: String) {
        items.removeAll { it.eventId == eventId && it.tier == tier }
    }

    fun clearCart() {
        items.clear()
    }

    fun getTotalAmount(): Double = items.sumOf { it.price * it.quantity }

    fun getTotalItemCount(): Int = items.sumOf { it.quantity }
}
