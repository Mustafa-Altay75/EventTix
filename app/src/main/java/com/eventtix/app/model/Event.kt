package com.eventtix.app.model

data class Event(
    var eventId: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = "",        // Seminer, Turnuva, Atölye, Konser
    val price: Double = 0.0,
    val stock: Int = 0,               // Kalan bilet kontenjanı
    val imageUrl: String = "",
    val eventDate: Long = 0L,
    val venueName: String = "",
    val latitude: Double = 40.7654,   // Varsayılan koordinat (Kocaeli)
    val longitude: Double = 29.9408,
    val available: Boolean = true     // Satışta mı / satıştan kaldırıldı mı
)