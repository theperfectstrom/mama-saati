package com.aile.kedimama.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.aile.kedimama.core.TurkishText
import com.aile.kedimama.data.model.PetSpecies
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Bildirimleri oluşturur/gösterir. Bildirim kimlikleri **kararlı** üretilir
 * (aynı öğün → aynı kimlik), böylece yinelenen bildirimler birikmez,
 * üzerine yazılır.
 */
@Singleton
class NotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    companion object {
        const val EXTRA_FAMILY_ID = "extra_family_id"
        const val EXTRA_MEAL_ID = "extra_meal_id"
        const val EXTRA_SCHEDULE_LABEL = "extra_schedule_label"

        const val ACTION_MARK_FED = "com.aile.kedimama.action.MARK_FED"

        /** Kararlı kimlik (negatif olmaması için abs alınır). */
        fun stableId(vararg parts: String): Int = abs(parts.joinToString("|").hashCode())

        fun reminderId(mealId: String): Int = stableId("reminder", mealId)
        fun fedId(mealId: String): Int = stableId("fed", mealId)
        fun ackId(mealId: String, actorUid: String): Int = stableId("ack", mealId, actorUid)
    }

    /** Mama saati geldi: yerel hatırlatıcı. */
    fun showReminder(
        familyId: String,
        mealId: String,
        catName: String,
        label: String,
        timeText: String,
        species: PetSpecies = PetSpecies.DEFAULT,
    ) {
        val content = "$catName — $label mama saati geldi: $timeText"

        val contentIntent = DeepLink.mealIntent(context, familyId, mealId)
        val contentPi = PendingIntent.getActivity(
            context,
            stableId("open", mealId),
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val markFedIntent = Intent(context, MarkFedReceiver::class.java).apply {
            action = ACTION_MARK_FED
            putExtra(EXTRA_FAMILY_ID, familyId)
            putExtra(EXTRA_MEAL_ID, mealId)
        }
        val markFedPi = PendingIntent.getBroadcast(
            context,
            stableId("action", mealId),
            markFedIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, NotificationChannels.reminderChannelId(species))
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle("${species.emoji} $catName — Mama saati")
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(contentPi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .addAction(0, "MAMA VERİLDİ", markFedPi)
            .build()

        notify(reminderId(mealId), notification)
    }

    /** Başka bir üye mama verdi (FCM veya yerel işlem sonrası). */
    fun showMealFed(
        familyId: String,
        mealId: String,
        actorName: String,
        catName: String,
        plannedTimeText: String,
        species: PetSpecies = PetSpecies.DEFAULT,
    ) {
        val title = "${species.emoji} Mama verildi"
        val content = "${TurkishText.possessive(catName)} maması $actorName tarafından verildi ($plannedTimeText öğünü)."
        val notification = NotificationCompat.Builder(context, NotificationChannels.familyFedChannelId(species))
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(deepLink(context, familyId, mealId))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .build()
        notify(fedId(mealId), notification)
    }

    /** Bir üye "mama verildi" işlemini geri aldı. */
    fun showMealUndone(
        familyId: String,
        mealId: String,
        actorName: String,
        catName: String,
        plannedTimeText: String,
        species: PetSpecies = PetSpecies.DEFAULT,
    ) {
        val title = "↩️ Geri alındı"
        val content = "${actorName}, $catName için $plannedTimeText öğününün \"mama verildi\" işaretini geri aldı."
        // "Verildi" bölümünde "Geri alındı" bildirimi, "Görüldü" bildirimiyle
        // aynı sesi çalsın.
        val notification = NotificationCompat.Builder(context, NotificationChannels.familySeenChannelId(species))
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(deepLink(context, familyId, mealId))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .build()
        notify(fedId(mealId), notification)
    }

    /** Bir üye "gördüm" (OK) verdi. */
    fun showMealAck(
        familyId: String,
        mealId: String,
        actorUid: String,
        actorName: String,
        catName: String,
        plannedTimeText: String,
        species: PetSpecies = PetSpecies.DEFAULT,
    ) {
        val title = "👀 Gördü bildirimi"
        val content = "$actorName, $catName için $plannedTimeText öğününü gördüğünü bildirdi."
        val notification = NotificationCompat.Builder(context, NotificationChannels.familySeenChannelId(species))
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(deepLink(context, familyId, mealId))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .build()
        notify(ackId(mealId, actorUid), notification)
    }

    /**
     * Sahibin gönderdiği **deneme** bildirimi; tüm aile üyelerine ulaşır.
     * Türün aile bildirim kanalını kullanır (ses/öncelik tutarlı olsun).
     */
    fun showTest(
        familyId: String,
        actorName: String,
        species: PetSpecies = PetSpecies.DEFAULT,
    ) {
        val title = "🔔 Test bildirimi"
        val content = "Mama Saati test bildirimi çalışıyor 🐾 (gönderen: $actorName)"
        val notification = NotificationCompat.Builder(context, NotificationChannels.familyChannelId(species))
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .build()
        notify(stableId("test", familyId), notification)
    }

    /** Düşük öncelikli sonuç bildirimi (ör. bildirim düğmesinden mama verildi). */
    fun showLocalResult(mealId: String, message: String) {
        val notification = NotificationCompat.Builder(context, NotificationChannels.SYNC)
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle("Mama Saati")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .build()
        notify(stableId("result", mealId), notification)
    }

    fun cancelReminder(mealId: String) {
        NotificationManagerCompat.from(context).cancel(reminderId(mealId))
    }

    private fun deepLink(context: Context, familyId: String, mealId: String): PendingIntent =
        PendingIntent.getActivity(
            context,
            stableId("open", mealId),
            DeepLink.mealIntent(context, familyId, mealId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun notify(id: Int, notification: android.app.Notification) {
        runCatching {
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }
}