package com.aile.kedimama.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * "Mama günü" penceresi.
 *
 * Gece yarısına yakın mama saatleri (ör. 00:00 "gece yatış maması") takvim gününün
 * **başına** değil, o gecenin **sonuna** aittir. Bu yüzden mama günü 04:00'te başlar:
 * 04:00'ten önceki anlar bir önceki mantıksal güne sayılır.
 *
 * Örnek:
 * - 11 Ekim 23:55 → mantıksal gün **11 Ekim** (00:00 maması birazdan geliyor).
 * - 12 Ekim 00:05 → yine **11 Ekim** (henüz gün dönmedi).
 * - 12 Ekim 04:05 → **12 Ekim**.
 *
 * Saati 04:00'ten önce olan bir mama saati, mantıksal günün **ertesi** takvim gününde
 * tetiklenir; böylece "00:00" akşam eklenince "23 saat gecikti" görünmez, yaklaşan
 * öğün olarak görünür.
 */
object DayWindow {

    /** Mama gününün başladığı saat. Bu saatten öncesi önceki güne aittir. */
    const val START_HOUR = 4

    /** Verilen ana karşılık gelen mantıksal (mama) günü. */
    fun logicalDate(instant: Instant, zone: ZoneId): LocalDate =
        instant.minus(START_HOUR.toLong(), ChronoUnit.HOURS).atZone(zone).toLocalDate()

    /** Bir mama saatinde (hour) öğünün gerçek takvim günü: erken saatler ertesi güne düşer. */
    fun occurrenceDate(logicalDate: LocalDate, hour: Int): LocalDate =
        if (hour < START_HOUR) logicalDate.plusDays(1) else logicalDate

    /** Mantıksal gün + saat dilimi için öğünün gerçek zamanı. */
    fun plannedAt(logicalDate: LocalDate, hour: Int, minute: Int, zone: ZoneId): Instant {
        val day = occurrenceDate(logicalDate, hour)
        return day.atTime(hour, minute).atZone(zone).toInstant()
    }

    /** Mantıksal günün başlangıç anı (04:00). Sorgu pencereleri için kullanılır. */
    fun windowStart(logicalDate: LocalDate, zone: ZoneId): Instant =
        logicalDate.atTime(START_HOUR, 0).atZone(zone).toInstant()

    /**
     * Bir mama saatinin mantıksal gün içindeki sıra anahtarı (dakika).
     * 04:00 → 0, 06:30 → 150, …, 00:00 → 1200 (mantıksal günün sonu).
     * Mama saatleri bu anahtara göre sıralanır; böylece yeni eklenen saat
     * saatine göre doğru konuma yerleşir (en alta düşmez) ve ana ekrandaki
     * öğün sırasıyla tutarlı olur.
     */
    fun orderKey(hour: Int, minute: Int): Int {
        val dayMinutes = 24 * 60
        return (hour * 60 + minute - START_HOUR * 60 + dayMinutes) % dayMinutes
    }
}
