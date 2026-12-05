package com.eventtix.app.model

import com.google.firebase.firestore.Exclude
import kotlin.math.round

data class Event(
    var eventId: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = "",        // Seminer, Turnuva, Atölye, Konser
    val price: Double = 0.0,          // Standart bilet fiyatı
    val stock: Int = 0,               // Toplam kalan bilet kontenjanı
    val imageUrl: String = "",
    val eventDate: Long = 0L,
    val venueName: String = "",
    val latitude: Double = 40.7654,   // Varsayılan koordinat (Kocaeli)
    val longitude: Double = 29.9408,
    val available: Boolean = true,    // Satışta mı / satıştan kaldırıldı mı
    val studentPrice: Double = -1.0,  // -1 ise standart fiyattan otomatik hesaplanır
    val vipPrice: Double = -1.0,      // -1 ise standart fiyattan otomatik hesaplanır
    val studentStock: Int = -1,       // Öğrenci katmanı kontenjanı
    val standardStock: Int = -1,      // Standart katmanı kontenjanı
    val vipStock: Int = -1,           // VIP katmanı kontenjanı
    val reservedSeats: List<String> = emptyList(), // Satılmış koltuklar (örn: A1, B3)
    val waitlistUserIds: List<String> = emptyList() // Tükenen etkinlikte sırada bekleyen kullanıcı UID'leri
) {
    @Exclude
    fun hasExplicitTierStocks(): Boolean {
        return studentStock >= 0 || standardStock >= 0 || vipStock >= 0
    }

    @Exclude
    fun resolvedStudentPrice(): Double {
        return when {
            studentPrice >= 0.0 -> studentPrice
            price <= 0.0 -> 0.0
            else -> round(price * 0.65)
        }
    }

    @Exclude
    fun resolvedStandardPrice(): Double = price.coerceAtLeast(0.0)

    @Exclude
    fun resolvedVipPrice(): Double {
        return when {
            vipPrice >= 0.0 -> vipPrice
            price <= 0.0 -> 0.0
            else -> round(price * 1.60)
        }
    }

    @Exclude
    fun priceForTier(tier: String): Double = when (tier) {
        TIER_STUDENT -> resolvedStudentPrice()
        TIER_VIP -> resolvedVipPrice()
        else -> resolvedStandardPrice()
    }

    @Exclude
    fun stockForTier(tier: String): Int {
        if (hasExplicitTierStocks()) {
            return when (tier) {
                TIER_STUDENT -> studentStock.coerceAtLeast(0)
                TIER_VIP -> vipStock.coerceAtLeast(0)
                else -> standardStock.coerceAtLeast(0)
            }
        }
        val total = stock.coerceAtLeast(0)
        val stu = (total * 30) / 100
        val vip = (total * 20) / 100
        val std = (total - stu - vip).coerceAtLeast(0)
        return when (tier) {
            TIER_STUDENT -> stu
            TIER_VIP -> vip
            else -> std
        }
    }

    @Exclude
    fun totalEffectiveStock(): Int {
        return if (hasExplicitTierStocks()) {
            stockForTier(TIER_STUDENT) + stockForTier(TIER_STANDARD) + stockForTier(TIER_VIP)
        } else {
            stock.coerceAtLeast(0)
        }
    }

    companion object {
        const val TIER_STUDENT = "Öğrenci"
        const val TIER_STANDARD = "Standart"
        const val TIER_VIP = "VIP"

        val VIP_SEATS = listOf("A1", "A2", "A3", "A4", "A5")
        val STANDARD_ROW_B = listOf("B1", "B2", "B3", "B4", "B5")
        val STANDARD_ROW_C = listOf("C1", "C2", "C3", "C4", "C5")
        val STUDENT_SEATS = listOf("D1", "D2", "D3", "D4", "D5")

        fun tierForSeat(seatCode: String): String {
            return when {
                seatCode.startsWith("A", ignoreCase = true) -> TIER_VIP
                seatCode.startsWith("D", ignoreCase = true) -> TIER_STUDENT
                else -> TIER_STANDARD
            }
        }
    }
}
