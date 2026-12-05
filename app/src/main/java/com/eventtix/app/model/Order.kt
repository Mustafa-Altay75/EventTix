package com.eventtix.app.model

data class Order(
    var orderId: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val items: List<OrderItem> = emptyList(),
    val totalAmount: Double = 0.0,
    val status: String = "Beklemede", // Admin onaylayınca "Onaylandı" olur
    val orderDate: Long = System.currentTimeMillis()
)

data class OrderItem(
    val eventId: String = "",
    val title: String = "",
    val unitPrice: Double = 0.0,
    val quantity: Int = 0
)