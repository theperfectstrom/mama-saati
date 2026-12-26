package com.aile.kedimama.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Türkçe yerel ayarlı tarih/saat biçimlendirme yardımcıları.
 * Mama saatleri her zaman **yerel saat dilimine** göre hesaplanır; yaz saati (DST)
 * değişimleri [ZoneId] üzerinden otomatik doğru işlenir.
 */
object TimeFormat {

    val TR: Locale = Locale.forLanguageTag("tr-TR")

    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", TR)
    private val dayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM EEEE", TR)
    private val shortDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", TR)
    private val dateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy HH:mm", TR)

    fun time(instant: Instant, zone: ZoneId): String =
        timeFormatter.format(instant.atZone(zone).toLocalTime())

    fun time(hour: Int, minute: Int): String = "%02d:%02d".format(hour, minute)

    fun day(date: LocalDate): String = dayFormatter.format(date).lowercaseFirstTurkish()

    fun shortDay(date: LocalDate): String = shortDayFormatter.format(date)

    fun dateTime(instant: Instant, zone: ZoneId): String =
        dateTimeFormatter.format(instant.atZone(zone))

    /** Yerel saat + tarihi [Instant]'e çevirir (DST güvenli). */
    fun toInstant(date: LocalDate, hour: Int, minute: Int, zone: ZoneId): Instant =
        date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant()

    /** "2 saat 15 dakika" biçiminde Türkçe süre metni. */
    fun duration(seconds: Long): String {
        if (seconds <= 0) return "0 dakika"
        val totalMinutes = seconds / 60
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 && minutes > 0 -> "$hours saat $minutes dakika"
            hours > 0 -> "$hours saat"
            else -> "$minutes dakika"
        }
    }

    /** Gecikme dakikasını Türkçe metne çevirir. */
    fun lateBy(minutes: Long): String = when {
        minutes < 60 -> "${minutes} dakika gecikti"
        else -> "${minutes / 60} saat ${minutes % 60} dakika gecikti"
    }

    private fun String.lowercaseFirstTurkish(): String =
        replaceFirstChar { if (it.isUpperCase()) it.lowercase(TR) else it.toString() }
}
