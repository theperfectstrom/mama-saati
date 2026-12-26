package com.aile.kedimama.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Türkçe biçimlendirme ve yerel saat → Instant dönüşümü. */
class TimeFormatTest {

    private val zone: ZoneId = ZoneId.of("Europe/Istanbul")

    @Test
    fun `time formats with leading zeros`() {
        assertEquals("08:00", TimeFormat.time(8, 0))
        assertEquals("20:05", TimeFormat.time(20, 5))
    }

    @Test
    fun `toInstant maps local time to correct UTC instant`() {
        // Europe/Istanbul kışın UTC+3: 08:00 yerel = 05:00 UTC.
        val instant = TimeFormat.toInstant(LocalDate.of(2026, 1, 15), 8, 0, zone)
        assertEquals(Instant.parse("2026-01-15T05:00:00Z"), instant)
    }

    @Test
    fun `time from instant round trips with local zone`() {
        val instant = Instant.parse("2026-01-15T05:00:00Z")
        assertEquals("08:00", TimeFormat.time(instant, zone))
    }

    @Test
    fun `duration humanizes hours and minutes`() {
        assertEquals("2 saat 15 dakika", TimeFormat.duration(2 * 3600L + 15 * 60L))
        assertEquals("1 saat", TimeFormat.duration(3600L))
        assertEquals("45 dakika", TimeFormat.duration(45 * 60L))
        assertEquals("0 dakika", TimeFormat.duration(0L))
    }

    @Test
    fun `lateBy humanizes delay`() {
        assertEquals("30 dakika gecikti", TimeFormat.lateBy(30))
        assertEquals("1 saat 5 dakika gecikti", TimeFormat.lateBy(65))
    }

    @Test
    fun `shortDay is deterministic for a fixed date`() {
        assertEquals("11 Eki", TimeFormat.shortDay(LocalDate.of(2026, 10, 11)))
    }
}