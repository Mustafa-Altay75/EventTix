package com.eventtix.app.model

import com.google.firebase.firestore.Exclude
import kotlin.math.abs

data class Order(
    var orderId: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val items: List<OrderItem> = emptyList(),
    val totalAmount: Double = 0.0,
    val status: String = "Beklemede", // Admin onaylayınca "Onaylandı" olur
    val orderDate: Long = System.currentTimeMillis(),
    val ticketCode: String = "",      // Kısa dijital bilet kodu (örn: EVT-4829)
    val couponCode: String = "",      // Kullanılan kupon kodu (varsa)
    val discountAmount: Double = 0.0, // Uygulanan indirim tutarı
    val checkedIn: Boolean = false,   // Admin doğrulama / giriş yapıldı mı
    val transferredFromEmail: String = "", // Başka hesaptan devredildiyse önceki sahibi
    val paymentMethod: String = "Standart", // "EventTix Cüzdan" veya "Standart"
    val refunded: Boolean = false     // İptal edilip cüzdana iade edildi mi
) {
    @Exclude
    fun resolvedTicketCode(): String {
        if (ticketCode.isNotBlank()) return ticketCode
        val seed = abs(orderId.hashCode()) % 9000 + 1000
        return "EVT-$seed"
    }

    companion object {
        fun generateTicketCode(): String {
            val number = (1000..9999).random()
            return "EVT-$number"
        }
    }
}

data class OrderItem(
    val eventId: String = "",
    val title: String = "",
    val category: String = "",
    val tier: String = Event.TIER_STANDARD,
    val unitPrice: Double = 0.0,
    val quantity: Int = 0,
    val seats: List<String> = emptyList(),
    val eventDate: Long = 0L,
    val venueName: String = ""
)
