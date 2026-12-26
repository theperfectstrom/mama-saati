package com.aile.kedimama.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.net.Uri
import com.aile.kedimama.R
import com.aile.kedimama.data.model.PetSpecies
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bildirim kanalları. Yerel hatırlatıcılar ve uzak (aile) bildirimleri ayrı
 * kanallardadır; böylece aynı olay için çift bildirim oluşmaz ve kullanıcı
 * her kanalı ayrı yönetebilir.
 *
 * Ses notu: Android 8+ (API 26+) bildirim sesini **kanal** düzeyinde tutar ve
 * bir kanal oluşturulduktan sonra uygulama kodu o kanalın sesini değiştiremez.
 * Bu yüzden tür bazlı ses için kanal kimlikleri tür adını içerir (`*_<tür>_v4`)
 * ve eski kanallar silinir. Ses dosyası değiştiğinde kanal sürümü artırılır
 * (`_v3` → `_v4`) ki yeni ses tüm cihazlarda devreye girsin. Özel sesi tanımlı olmayan türler, sistem varsayılan
 * bildirim sesini kullanan ortak kanallara düşer (ileride ses eklenebilir).
 *
 * Bildirim türleri (her biri **ayrı** kanal/ses):
 * - Hatırlatma (`reminder_*`) → kedi sesi
 * - Mama verildi (`family_fed_*`) → yeme sesi
 * - Gördüm / onay (`family_seen_*`) → görüldü sesi
 * - Geri alındı + test (`family_*`) → kedi sesi
 */
@Singleton
class NotificationChannels @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    companion object {
        /** Tür bazlı özel bildirim sesi olan türler. Şimdilik yalnızca kedi (kedi sesi). */
        internal val SPECIES_SOUNDS: Map<PetSpecies, Int> = mapOf(
            PetSpecies.CAT to R.raw.kedi_sesi,
        )

        /** "Mama verildi" için tür bazlı özel bildirim sesi. */
        internal val SPECIES_SOUNDS_FED: Map<PetSpecies, Int> = mapOf(
            PetSpecies.CAT to R.raw.yeme_sesi,
        )

        /** "Gördüm" (onay) bildirimi için tür bazlı özel bildirim sesi. */
        internal val SPECIES_SOUNDS_SEEN: Map<PetSpecies, Int> = mapOf(
            PetSpecies.CAT to R.raw.goruldu,
        )

        /** Özel sesi olmayan türlerin kullandığı (sistem varsayılan sesli) kanallar. */
        const val REMINDER_DEFAULT = "reminder_default_v4"
        const val FAMILY_DEFAULT = "family_default_v4"
        const val FAMILY_FED_DEFAULT = "family_fed_default_v4"
        const val FAMILY_SEEN_DEFAULT = "family_seen_default_v4"

        /** Senkronizasyon durumu (düşük öncelik). */
        const val SYNC = "sync_channel_v4"

        /**
         * Artık kullanılmayan kanal kimlikleri (temizlenir).
         *
         * DİKKAT: Buraya **yalnızca gerçekten kullanılmayan** eski kimlikler
         * yazılır. Aktif bir kanal kimliği (ör. `family_fed_cat_v4`) buraya
         * eklenirse [ensure] onu her açılışta silip yeniden oluşturur ve
         * kullanıcının o kanal için yaptığı ayarları (ses/önem) sıfırlar.
         * Bu yüzden aktif kimlikler kesinlikle bu listeye eklenmemelidir;
         * [activeChannelIds] ile çakışma regresyon testiyle korunur.
         */
        internal val LEGACY = listOf(
            "reminder_channel", "family_channel", "sync_channel",
            "reminder_channel_v2", "family_channel_v2", "sync_channel_v2",
            // v3 kanalları
            "reminder_default_v3", "family_default_v3", "sync_channel_v3",
            "reminder_cat_v3", "family_cat_v3",
        )

        /** Hatırlatma kanalı: türün özel sesi varsa o kanal, yoksa varsayılan. */
        fun reminderChannelId(species: PetSpecies): String =
            if (SPECIES_SOUNDS.containsKey(species)) "reminder_${species.code}_v4" else REMINDER_DEFAULT

        /** Aile bildirimi kanalı: türün özel sesi varsa o kanal, yoksa varsayılan. */
        fun familyChannelId(species: PetSpecies): String =
            if (SPECIES_SOUNDS.containsKey(species)) "family_${species.code}_v4" else FAMILY_DEFAULT

        /** Mama verildi bildirimi kanalı: ayrı ses için. */
        fun familyFedChannelId(species: PetSpecies): String =
            if (SPECIES_SOUNDS_FED.containsKey(species)) "family_fed_${species.code}_v4" else FAMILY_FED_DEFAULT

        /** "Gördüm" onay bildirimi kanalı: kendine özgü ses için. */
        fun familySeenChannelId(species: PetSpecies): String =
            if (SPECIES_SOUNDS_SEEN.containsKey(species)) "family_seen_${species.code}_v4" else FAMILY_SEEN_DEFAULT

        /** Bir tür için kullanılan tüm aktif kanal kimlikleri (regresyon koruması). */
        internal fun activeChannelIds(species: PetSpecies): Set<String> = setOf(
            reminderChannelId(species),
            familyChannelId(species),
            familyFedChannelId(species),
            familySeenChannelId(species),
        )
    }

    fun ensure() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Eski kanalları kaldır; yeni ses/kanal yapısının devreye girmesi için gerekli.
        LEGACY.forEach { manager.deleteNotificationChannel(it) }

        val channels = mutableListOf<NotificationChannel>()

        channels += defaultChannel(
            REMINDER_DEFAULT,
            "Mama hatırlatıcıları",
            "Günlük mama saatlerinde gösterilen hatırlatıcılar.",
        )
        channels += defaultChannel(
            FAMILY_DEFAULT,
            "Aile bildirimleri",
            "Aile üyelerinin mama işlemleri ve güncel durumlar.",
        )
        channels += defaultChannel(
            FAMILY_FED_DEFAULT,
            "Aile bildirimleri (Mama verildi)",
            "Bir üye mamayı verdiğinde gösterilen bildirim.",
        )
        channels += defaultChannel(
            FAMILY_SEEN_DEFAULT,
            "Aile bildirimleri (Gördüm)",
            "Bir üye \"gördüm\" işaretlediğinde gösterilen bildirim.",
        )

        SPECIES_SOUNDS.forEach { (species, res) ->
            val sound = Uri.parse("android.resource://${context.packageName}/$res")
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            channels += speciesChannel(
                reminderChannelId(species),
                "Mama hatırlatıcıları (${species.label})",
                "Günlük mama saatlerinde gösterilen hatırlatıcılar.",
                sound,
                attrs,
            )
            channels += speciesChannel(
                familyChannelId(species),
                "Aile bildirimleri (${species.label})",
                "Aile üyelerinin mama işlemleri ve güncel durumlar.",
                sound,
                attrs,
            )
        }

        SPECIES_SOUNDS_FED.forEach { (species, res) ->
            val sound = Uri.parse("android.resource://${context.packageName}/$res")
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            channels += speciesChannel(
                familyFedChannelId(species),
                "Mama verildi (${species.label})",
                "Bir üye mamayı verdiğinde gösterilen bildirim.",
                sound,
                attrs,
            )
        }

        SPECIES_SOUNDS_SEEN.forEach { (species, res) ->
            val sound = Uri.parse("android.resource://${context.packageName}/$res")
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            channels += speciesChannel(
                familySeenChannelId(species),
                "Gördüm (${species.label})",
                "Bir üye \"gördüm\" işaretlediğinde gösterilen bildirim.",
                sound,
                attrs,
            )
        }

        channels += NotificationChannel(
            SYNC, "Senkronizasyon", NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Çevrimdışı bekleyen işlemler ve senkronizasyon durumu."
            setShowBadge(false)
        }

        manager.createNotificationChannels(channels)
    }

    /** Yüksek öncelikli kanal. `setSound` çağrılmazsa sistem varsayılan sesi kullanılır. */
    private fun defaultChannel(id: String, name: String, desc: String): NotificationChannel =
        NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
            description = desc
            enableVibration(true)
            setShowBadge(true)
        }

    /** Yüksek öncelikli, verilen özel sesi çalan kanal. */
    private fun speciesChannel(
        id: String,
        name: String,
        desc: String,
        sound: Uri,
        attrs: AudioAttributes,
    ): NotificationChannel =
        NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
            description = desc
            enableVibration(true)
            setShowBadge(true)
            setSound(sound, attrs)
        }
}
