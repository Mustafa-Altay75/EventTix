package com.eventtix.app.model

data class User(
    val uid: String = "",
    val fullName: String = "",
    val email: String = "",
    val role: String = "user",        // "user" veya "admin"
    val active: Boolean = true,       // Hesap pasifleştirme kontrolü
    val createdAt: Long = System.currentTimeMillis(),
    val favoriteEventIds: List<String> = emptyList(),
    val walletBalance: Double = DEFAULT_DEMO_BALANCE // Kayıt anında 1500 TL demo bakiyesi
) {
    companion object {
        const val DEFAULT_DEMO_BALANCE = 1500.0
    }
}
