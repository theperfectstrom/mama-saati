package com.aile.kedimama.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** [TurkishText.possessive] ünlü uyumu ve kaynaştırma harfi testleri. */
class TurkishTextTest {

    @Test
    fun `sert sessizle biten isimler`() {
        assertEquals("Tarçın'ın", TurkishText.possessive("Tarçın"))
        assertEquals("Pamuk'un", TurkishText.possessive("Pamuk"))
        assertEquals("Maviş'in", TurkishText.possessive("Maviş"))
        assertEquals("Deniz'in", TurkishText.possessive("Deniz"))
        assertEquals("Gofret'in", TurkishText.possessive("Gofret"))
        assertEquals("Minnoş'un", TurkishText.possessive("Minnoş"))
        assertEquals("Karabaş'ın", TurkishText.possessive("Karabaş"))
        assertEquals("Boncuk'un", TurkishText.possessive("Boncuk"))
    }

    @Test
    fun `unluyle biten isimlerde kaynastirma n`() {
        assertEquals("Bobi'nin", TurkishText.possessive("Bobi"))
        assertEquals("Ali'nin", TurkishText.possessive("Ali"))
        assertEquals("Su'nun", TurkishText.possessive("Su"))
        assertEquals("Boncu'nun", TurkishText.possessive("Boncu"))
        assertEquals("Üzüm'ün", TurkishText.possessive("Üzüm"))
    }

    @Test
    fun `bos isim aynen doner`() {
        assertEquals("", TurkishText.possessive(""))
        assertEquals("   ", TurkishText.possessive("   "))
    }

    @Test
    fun `bastaki ve sondaki bosluk kirpilir`() {
        assertEquals("Tarçın'ın", TurkishText.possessive("  Tarçın  "))
    }
}
