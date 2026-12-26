package com.aile.kedimama.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.first

/**
 * Sistem olayları sonrası alarmları yeniden kurar:
 *
 * - Cihaz yeniden başladığında (BOOT_COMPLETED)
 * - Saat değiştiğinde (TIME_SET)
 * - Saat dilimi değiştiğinde (TIMEZONE_CHANGED)
 * - Uygulama güncellendiğinde (MY_PACKAGE_REPLACED)
 * - Kesin alarm izni değiştiğinde (SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
 *
 * Room'daki son bilinen mama saatlerine göre bugün/yarın alarmlarını kurar;
 * bu sayede alarm zinciri hiçbir sistem olayından etkilenmez.
 */
class RescheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        runInBackground(this, context) { entry ->
            val prefs = entry.prefs()
            val familyId = prefs.familyId.first() ?: return@runInBackground
            val scheduler = entry.reminderScheduler()
            val mealRepository = entry.mealRepository()

            mealRepository.ensureToday(familyId)
            scheduler.rescheduleAll(familyId)
        }
    }
}