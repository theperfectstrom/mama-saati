package com.aile.kedimama.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Davet kodu üretimi: uzunluk, karakter kümesi ve karışması muhtemel harflerin dışlanması. */
class FamilyInviteCodeTest {

    @Test
    fun `default code length is six`() {
        assertEquals(6, FamilyRepository.generateInviteCode().length)
    }

    @Test
    fun `custom code length is honored`() {
        assertEquals(8, FamilyRepository.generateInviteCode(8).length)
    }

    @Test
    fun `code uses unambiguous alphabet only`() {
        val allowed = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toSet()
        repeat(200) {
            val code = FamilyRepository.generateInviteCode()
            assertTrue("beklenmeyen karakter: $code", code.all { it in allowed })
        }
    }

    @Test
    fun `code excludes easily confused characters`() {
        repeat(200) {
            val code = FamilyRepository.generateInviteCode()
            assertFalse(code.contains('0'))
            assertFalse(code.contains('O'))
            assertFalse(code.contains('I'))
            assertFalse(code.contains('1'))
        }
    }
}