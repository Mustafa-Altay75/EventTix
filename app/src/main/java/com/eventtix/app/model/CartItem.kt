package com.eventtix.app.model

data class CartItem(
    val eventId: String = "",
    val title: String = "",
    val price: Double = 0.0,
    val imageUrl: String = "",
    var quantity: Int = 1,
    val maxStock: Int = 1
)