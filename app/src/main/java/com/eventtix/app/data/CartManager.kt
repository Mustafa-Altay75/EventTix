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

    fun getItems(): List<CartItem> = items.map { it.copy() }

    fun getQuantityInCart(eventId: String): Int {
        return items.firstOrNull { it.eventId == eventId }?.quantity ?: 0
    }

    fun addToCart(event: Event, quantity: Int): AddResult {
        if (event.stock <= 0 || !event.available) {
            return AddResult.OutOfStock
        }
        if (quantity <= 0) {
            return AddResult.ExceedsStock(remainingAddable = event.stock, maxStock = event.stock)
        }

        val existingIndex = items.indexOfFirst { it.eventId == event.eventId }
        return if (existingIndex >= 0) {
            val existing = items[existingIndex]
            val newTotal = existing.quantity + quantity
            if (newTotal > event.stock) {
                val remaining = (event.stock - existing.quantity).coerceAtLeast(0)
                AddResult.ExceedsStock(remainingAddable = remaining, maxStock = event.stock)
            } else {
                items[existingIndex] = existing.copy(
                    title = event.title,
                    price = event.price,
                    imageUrl = event.imageUrl,
                    quantity = newTotal,
                    maxStock = event.stock
                )
                AddResult.Success(newTotal)
            }
        } else {
            if (quantity > event.stock) {
                AddResult.ExceedsStock(remainingAddable = event.stock, maxStock = event.stock)
            } else {
                items.add(
                    CartItem(
                        eventId = event.eventId,
                        title = event.title,
                        price = event.price,
                        imageUrl = event.imageUrl,
                        quantity = quantity,
                        maxStock = event.stock
                    )
                )
                AddResult.Success(quantity)
            }
        }
    }

    fun increaseQuantity(eventId: String): Boolean {
        val index = items.indexOfFirst { it.eventId == eventId }
        if (index < 0) return false
        val item = items[index]
        if (item.quantity >= item.maxStock) return false
        items[index] = item.copy(quantity = item.quantity + 1)
        return true
    }

    fun decreaseQuantity(eventId: String) {
        val index = items.indexOfFirst { it.eventId == eventId }
        if (index < 0) return
        val item = items[index]
        if (item.quantity > 1) {
            items[index] = item.copy(quantity = item.quantity - 1)
        } else {
            items.removeAt(index)
        }
    }

    fun removeItem(eventId: String) {
        items.removeAll { it.eventId == eventId }
    }

    fun clearCart() {
        items.clear()
    }

    fun getTotalAmount(): Double = items.sumOf { it.price * it.quantity }

    fun getTotalItemCount(): Int = items.sumOf { it.quantity }
}
