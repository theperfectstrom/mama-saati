package com.aile.kedimama.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Öğün modeli: deterministik kimlik, durum geçişleri ve gecikme hesabı. */
class MealTest {

    private val zone: ZoneId = ZoneId.of("Europe/Istanbul")
    private val date: LocalDate = LocalDate.of(2026, 10, 11)

    private fun meal(
        plannedAt: Instant,
        status: MealStatus = MealStatus.PENDING,
        fedAt: Instant? = null,
    ) = Meal(
        id = Meal.idFor(date, "sabah"),
        familyId = "fam1",
        date = date,
        scheduleId = "sabah",
        plannedAt = plannedAt,
        status = status,
        fedByUid = null,
        fedByName = null,
        fedAt = fedAt,
    )

    @Test
    fun `mealId is deterministic and ISO formatted`() {
        assertEquals("2026-10-11_sabah", Meal.idFor(date, "sabah"))
        assertEquals(Meal.idFor(date, "aksam"), Meal.idFor(date, "aksam"))
    }

    @Test
    fun `pending meal before grace stays pending`() {
        val planned = Instant.parse("2026-10-11T05:00:00Z") // 08:00 TR
        val now = planned.plus(Duration.ofMinutes(5))
        assertEquals(MealStatus.PENDING, meal(planned).effectiveStatus(now))
    }

    @Test
    fun `pending meal after grace becomes late`() {
        val planned = Instant.parse("2026-10-11T05:00:00Z")
        val now = planned.plus(Duration.ofMinutes(16))
        assertEquals(MealStatus.LATE, meal(planned).effectiveStatus(now))
    }

    @Test
    fun `fed meal always reports fed regardless of time`() {
        val planned = Instant.parse("2026-10-11T05:00:00Z")
        val now = planned.plus(Duration.ofHours(5))
        val m = meal(planned, status = MealStatus.FED, fedAt = planned)
        assertEquals(MealStatus.FED, m.effectiveStatus(now))
    }

    @Test
    fun `lateMinutes is zero for on-time feed`() {
        val planned = Instant.parse("2026-10-11T05:00:00Z")
        val m = meal(planned, status = MealStatus.FED, fedAt = planned.plusSeconds(30))
        assertEquals(0L, m.lateMinutes(planned.plusSeconds(60), zone))
    }

    @Test
    fun `lateMinutes counts delay for late feed`() {
        val planned = Instant.parse("2026-10-11T05:00:00Z")
        val fedAt = planned.plus(Duration.ofMinutes(40))
        val m = meal(planned, status = MealStatus.FED, fedAt = fedAt)
        assertEquals(40L, m.lateMinutes(fedAt, zone))
    }

    @Test
    fun `lateMinutes for unfed past meal grows with time`() {
        val planned = Instant.parse("2026-10-11T05:00:00Z")
        val now = planned.plus(Duration.ofMinutes(90))
        assertEquals(90L, meal(planned).lateMinutes(now, zone))
    }

    @Test
    fun `default grace is fifteen minutes`() {
        assertEquals(15L, Meal.DEFAULT_GRACE_MINUTES)
        assertFalse(Meal.idFor(date, "x").isBlank())
        assertTrue(Meal.idFor(date, "x").contains("_"))
    }
}