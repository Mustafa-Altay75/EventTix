package com.eventtix.app.model

data class User(
    val uid: String = "",
    val fullName: String = "",
    val email: String = "",
    val role: String = "user",        // "user" veya "admin"
    val active: Boolean = true,       // Hesap pasifleştirme kontrolü
    val createdAt: Long = System.currentTimeMillis()
)