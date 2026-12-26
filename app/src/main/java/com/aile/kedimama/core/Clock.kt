package com.aile.kedimama.core

import java.time.Instant
import java.time.ZoneId

/**
 * Test edilebilirlik için saat soyutlaması. Üretimde [SystemClock] kullanılır.
 */
interface Clock {
    fun now(): Instant
    fun zone(): ZoneId
}

class SystemClock(zoneId: ZoneId = ZoneId.systemDefault()) : Clock {
    private val fixedZone: ZoneId = zoneId
    override fun now(): Instant = Instant.now()
    override fun zone(): ZoneId = fixedZone
}
