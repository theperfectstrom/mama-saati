package com.aile.kedimama.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mama saati sıralaması: mantıksal gün (04:00 başlangıç) anahtarı. */
class DayWindowTest {

    @Test
    fun `window starts at 04 00`() {
        assertEquals(0, DayWindow.orderKey(4, 0))
    }

    @Test
    fun `just before window start sorts last`() {
        assertEquals(1439, DayWindow.orderKey(3, 59))
    }

    @Test
    fun `midnight is the end of the logical day`() {
        assertEquals(1200, DayWindow.orderKey(0, 0))
    }

    @Test
    fun `typical feeding times sort in logical order`() {
        val keys = listOf(6 to 30, 12 to 30, 18 to 30, 0 to 0)
            .map { (h, m) -> DayWindow.orderKey(h, m) }
        assertEquals(keys.sorted(), keys)
    }

    @Test
    fun `a new afternoon time falls between morning and evening`() {
        val morning = DayWindow.orderKey(6, 30)
        val afternoon = DayWindow.orderKey(9, 0)
        val noon = DayWindow.orderKey(12, 30)
        assertTrue(morning < afternoon)
        assertTrue(afternoon < noon)
    }
}
