package com.aile.kedimama.notify

import com.aile.kedimama.R
import com.aile.kedimama.data.model.PetSpecies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bildirim türü → kanal → ses eşlemesini **kilitler** (regresyon koruması).
 *
 * Amaç: Geçmişte yaşanan "Gördüm bildirimi kedi sesi çalıyor" türü hataların
 * veya aktif bir kanalın yanlışlıkla `LEGACY` listesine eklenip her açılışta
 * sıfırlanmasının sessizce geri gelmesini engellemek.
 *
 * Bu testler davranışı (niyet edilen eşlemeyi) doğrular; uygulamayı birebir
 * tekrar etmez. Eşlemeyi bilinçli olarak değiştirirken bu test de güncellenmeli.
 */
class NotificationChannelsTest {

    private val cat = PetSpecies.CAT

    @Test
    fun `kedi icin kanal kimlikleri beklenen degerleri dondurur`() {
        assertEquals("reminder_cat_v4", NotificationChannels.reminderChannelId(cat))
        assertEquals("family_cat_v4", NotificationChannels.familyChannelId(cat))
        assertEquals("family_fed_cat_v4", NotificationChannels.familyFedChannelId(cat))
        assertEquals("family_seen_cat_v4", NotificationChannels.familySeenChannelId(cat))
    }

    @Test
    fun `her bildirim turu kendi ayri kanalini kullanir`() {
        val ids = NotificationChannels.activeChannelIds(cat)
        assertEquals(
            "Her tür (hatırlatma/mama verildi/gördüm/geri alındı) ayrı kanal kullanmalı",
            4,
            ids.size,
        )
    }

    @Test
    fun `goruldu bildirimi kedi sesi degil goruldu sesini calar`() {
        assertEquals(R.raw.goruldu, NotificationChannels.SPECIES_SOUNDS_SEEN[cat])
        assertNotEquals(
            "Gördüm bildirimi hatırlatma/aile (kedi sesi) kanalını kullanmamalı",
            NotificationChannels.SPECIES_SOUNDS[cat],
            NotificationChannels.SPECIES_SOUNDS_SEEN[cat],
        )
    }

    @Test
    fun `mama verildi sesi goruldu sesinden farkli`() {
        assertEquals(R.raw.yeme_sesi, NotificationChannels.SPECIES_SOUNDS_FED[cat])
        assertNotEquals(
            NotificationChannels.SPECIES_SOUNDS_FED[cat],
            NotificationChannels.SPECIES_SOUNDS_SEEN[cat],
        )
    }

    @Test
    fun `uc bildirim turu icin de kedi sesi birbirinden farkli`() {
        val sounds = listOfNotNull(
            NotificationChannels.SPECIES_SOUNDS[cat],
            NotificationChannels.SPECIES_SOUNDS_FED[cat],
            NotificationChannels.SPECIES_SOUNDS_SEEN[cat],
        )
        assertEquals(3, sounds.toSet().size)
    }

    @Test
    fun `aktif hicbir kanal legacy listesinde olmamali`() {
        // Aktif kanal LEGACY'e girerse ensure() onu her açılışta silip yeniden
        // oluşturur ve kullanıcının kanal ayarlarını sıfırlar.
        val active = NotificationChannels.activeChannelIds(cat) + setOf(
            NotificationChannels.REMINDER_DEFAULT,
            NotificationChannels.FAMILY_DEFAULT,
            NotificationChannels.FAMILY_FED_DEFAULT,
            NotificationChannels.FAMILY_SEEN_DEFAULT,
            NotificationChannels.SYNC,
        )
        val clash = active intersect NotificationChannels.LEGACY.toSet()
        assertTrue("Aktif kanal kimlikleri LEGACY ile çakışıyor: $clash", clash.isEmpty())
    }

    @Test
    fun `ozel sesi olmayan turler varsayilan ses kanallarina duser`() {
        val dog = PetSpecies.DOG
        assertEquals(NotificationChannels.REMINDER_DEFAULT, NotificationChannels.reminderChannelId(dog))
        assertEquals(NotificationChannels.FAMILY_DEFAULT, NotificationChannels.familyChannelId(dog))
        assertEquals(NotificationChannels.FAMILY_FED_DEFAULT, NotificationChannels.familyFedChannelId(dog))
        assertEquals(NotificationChannels.FAMILY_SEEN_DEFAULT, NotificationChannels.familySeenChannelId(dog))
    }
}
