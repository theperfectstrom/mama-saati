package com.aile.kedimama.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Navigasyon rotaları ve derin bağlantı desenleri. */
class RoutesTest {

    @Test
    fun `meal detail route builds correctly`() {
        assertEquals("meal/fam1/2026-10-11_sabah", Routes.mealDetail("fam1", "2026-10-11_sabah"))
    }

    @Test
    fun `meal detail route template matches argument names`() {
        assertTrue(Routes.MEAL_DETAIL.contains("{${Routes.ARG_FAMILY_ID}}"))
        assertTrue(Routes.MEAL_DETAIL.contains("{${Routes.ARG_MEAL_ID}}"))
    }

    @Test
    fun `deep link pattern uses kedimama scheme and meal host`() {
        assertEquals("kedimama://meal/{familyId}/{mealId}", Routes.DEEP_LINK_MEAL)
    }
}