package com.eventtix.app.model

data class CartItem(
    val eventId: String = "",
    val title: String = "",
    val category: String = "",
    val tier: String = Event.TIER_STANDARD,
    val price: Double = 0.0,
    val imageUrl: String = "",
    var quantity: Int = 1,
    val maxStock: Int = 1,
    val seats: List<String> = emptyList(),
    val eventDate: Long = 0L,
    val venueName: String = ""
) {
    fun cartKey(): String = "${eventId}_$tier"
}
