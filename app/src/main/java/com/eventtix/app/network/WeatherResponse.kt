package com.eventtix.app.network

import com.google.gson.annotations.SerializedName

data class WeatherResponse(
    @SerializedName("current_weather")
    val currentWeather: CurrentWeather?
)

data class CurrentWeather(
    @SerializedName("temperature")
    val temperature: Double,
    @SerializedName("windspeed")
    val windspeed: Double,
    @SerializedName("weathercode")
    val weathercode: Int
)

fun weatherCodeToTurkish(code: Int): String = when (code) {
    0 -> "Açık"
    1, 2, 3 -> "Parçalı Bulutlu"
    45, 48 -> "Sisli"
    51, 53, 55, 56, 57 -> "Çiseleyen Yağmur"
    61, 63, 65, 66, 67 -> "Yağmurlu"
    71, 73, 75, 77 -> "Kar Yağışlı"
    80, 81, 82 -> "Sağanak Yağışlı"
    85, 86 -> "Kar Sağanağı"
    95, 96, 99 -> "Gök Gürültülü Fırtına"
    else -> "Bilinmiyor"
}
