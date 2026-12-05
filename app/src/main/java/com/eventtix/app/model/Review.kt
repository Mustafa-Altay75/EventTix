package com.eventtix.app.model

data class Review(
    var reviewId: String = "",
    val eventId: String = "",
    val userId: String = "",
    val userName: String = "",
    val rating: Float = 5f,
    val comment: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
