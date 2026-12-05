package com.eventtix.app.util

import java.util.Locale
import java.util.concurrent.TimeUnit

object CountdownUtils {

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")

    fun formatRemainingTime(remainingMillis: Long): String {
        if (remainingMillis <= 0L) {
            return "Etkinlik başladı / tamamlandı"
        }
        val days = TimeUnit.MILLISECONDS.toDays(remainingMillis)
        val hours = TimeUnit.MILLISECONDS.toHours(remainingMillis) % 24
        val minutes = TimeUnit.MILLISECONDS.toMinutes(remainingMillis) % 60
        val seconds = TimeUnit.MILLISECONDS.toSeconds(remainingMillis) % 60
        return String.format(
            turkishLocale,
            "Etkinliğe: %02dg %02ds %02ddk %02dsn",
            days,
            hours,
            minutes,
            seconds
        )
    }
}
