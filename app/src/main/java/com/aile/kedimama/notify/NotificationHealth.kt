package com.aile.kedimama.notify

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.aile.kedimama.MainActivity
import com.aile.kedimama.data.model.PetSpecies

data class ChannelHealthRow(val label:String,val id:String,val state:ChannelHealth)
data class NotificationHealthSnapshot(
    val appAllowed:Boolean,
    val exactAlarmAllowed:Boolean,
    val batteryUnrestricted:Boolean,
    val notificationVolume:Int,
    val doNotDisturb:Boolean,
    val channels:List<ChannelHealthRow>,
)

object NotificationHealth {
    private const val TEST_TAG = "notification_health_local"
    private const val TEST_ID = 7301

    fun read(c:Context,species:PetSpecies):NotificationHealthSnapshot {
        val manager=c.getSystemService(NotificationManager::class.java)
        val allowed=NotificationManagerCompat.from(c).areNotificationsEnabled()
        val channels=listOf(
            "Mama hatırlatması" to NotificationChannels.reminderChannelId(species),
            "Mama verildi" to NotificationChannels.familyFedChannelId(species),
            "Gördüm" to NotificationChannels.familySeenChannelId(species),
            "Geri alındı / test" to NotificationChannels.familyChannelId(species),
        ).map { (label,id) ->
            val channel=manager.getNotificationChannel(id)
            val groupBlocked=Build.VERSION.SDK_INT>=28 && channel?.group?.let { manager.getNotificationChannelGroup(it)?.isBlocked }==true
            ChannelHealthRow(label,id,NotificationHealthRules.channel(
                allowed,channel!=null,channel?.importance==NotificationManager.IMPORTANCE_NONE,groupBlocked,
                channel?.sound!=null,(channel?.importance ?: 0)>=NotificationManager.IMPORTANCE_DEFAULT,
            ))
        }
        val audio=c.getSystemService(AudioManager::class.java)
        return NotificationHealthSnapshot(
            appAllowed=allowed,
            exactAlarmAllowed=Build.VERSION.SDK_INT<31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
            batteryUnrestricted=c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName),
            notificationVolume=audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION),
            doNotDisturb=manager.currentInterruptionFilter!=NotificationManager.INTERRUPTION_FILTER_ALL,
            channels=channels,
        )
    }

    /** Local phone only. Does not send FCM, write meals or contact other family members. */
    @SuppressLint("MissingPermission")
    fun test(c:Context,species:PetSpecies):String {
        val snapshot=read(c,species)
        if(!snapshot.appAllowed)return "Bildirim izni kapalı; önce telefon ayarlarından açın."
        val channel=snapshot.channels.first { it.id==NotificationChannels.familyChannelId(species) }
        if(channel.state in setOf(ChannelHealth.BLOCKED,ChannelHealth.MISSING,ChannelHealth.APP_BLOCKED))
            return "Test kanalı kapalı veya eksik; kanal ayarlarını kontrol edin."
        return try {
            val pending=PendingIntent.getActivity(c,TEST_ID,Intent(c,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification=NotificationCompat.Builder(c,channel.id)
                .setSmallIcon(android.R.drawable.ic_menu_agenda)
                .setContentTitle("Mama Saati · Bu telefon testi")
                .setContentText("Bu bildirim yalnız bu telefonda oluşturuldu. Aileye mesaj gönderilmedi.")
                .setStyle(NotificationCompat.BigTextStyle().bigText("Bu bildirim yalnız bu telefonda oluşturuldu. Aileye mesaj gönderilmedi."))
                .setContentIntent(pending).setAutoCancel(true).setTimeoutAfter(60000)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT).build()
            NotificationManagerCompat.from(c).notify(TEST_TAG,TEST_ID,notification)
            "Test Android'e iletildi. Bildirim perdesinden görünmesini ve sesi kendiniz kontrol edin."
        } catch (_:SecurityException) { "Bildirim izni değişti; ayarları yeniden kontrol edin." }
    }
}
