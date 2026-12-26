package com.aile.kedimama.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aile.kedimama.core.TimeFormat
import com.aile.kedimama.data.model.MealStatus
import com.aile.kedimama.data.model.PetSpecies
import kotlinx.coroutines.flow.first

/**
 * AlarmManager alarmı tetiklendiğinde çalışır.
 *
 * 1. Mama saati Room'dan okunur; silinmiş veya devre dışı bırakılmışsa hiçbir şey yapılmaz
 *    (silinen saatin eski alarmları böylece zararsız kalır).
 * 2. Öğün durumu okunur; **FED ise bildirim gösterilmez** (çift bildirim engeli).
 *    Bildirim tercihi kapalıysa da sessizce işlenir.
 * 3. Hatırlatma bildirimi gösterilir.
 * 4. Normal (ilk) tetiklemede aynı saatin ertesi günkü alarmı kurulur (bozulmaz zincir).
 * 5. Öğün verilmediyse **5 dakika sonra** tekrar hatırlatmak için alarm kurulur; bu
 *    zincir öğün "mama verildi" olana kadar sürer ([ReminderScheduler.scheduleRetry]).
 *
 * Receiver Hilt ile enjekte edilemediği için [AppEntryPoint] kullanılır.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val familyId = intent.getStringExtra(NotificationHelper.EXTRA_FAMILY_ID)
        val mealId = intent.getStringExtra(NotificationHelper.EXTRA_MEAL_ID)
        val scheduleId = intent.getStringExtra(EXTRA_SCHEDULE_ID)
        if (familyId == null || mealId == null || scheduleId == null) return

        val isRetry = intent.action == ReminderScheduler.ACTION_RETRY

        runInBackground(this, context) { entry ->
            val mealDao = entry.mealDao()
            val familyDao = entry.familyDao()
            val scheduleDao = entry.scheduleDao()
            val helper = entry.notificationHelper()
            val scheduler = entry.reminderScheduler()
            val prefs = entry.prefs()

            // Mama saati silinmiş veya devre dışı bırakılmışsa hatırlatma yapma.
            val schedule = scheduleDao.getForFamily(familyId).firstOrNull { it.id == scheduleId }
            if (schedule == null || !schedule.enabled) return@runInBackground

            val meal = mealDao.get(mealId)
            val alreadyFed = meal != null && MealStatus.fromWire(meal.status) == MealStatus.FED
            val notificationsEnabled = prefs.notificationsEnabled.first()

            if (!alreadyFed && notificationsEnabled) {
                val family = familyDao.get(familyId)
                val species = PetSpecies.fromCode(family?.species)
                val catName = family?.catName
                    .takeIf { !it.isNullOrBlank() } ?: species.label
                val label = schedule.label.takeIf { it.isNotBlank() } ?: "Mama saati"
                helper.showReminder(
                    familyId = familyId,
                    mealId = mealId,
                    catName = catName,
                    label = label,
                    timeText = TimeFormat.time(schedule.hour, schedule.minute),
                    species = species,
                )
            }

            if (isRetry) {
                // Öğün verilene kadar 5 dakikada bir tekrar hatırlat.
                if (!alreadyFed && notificationsEnabled) {
                    scheduler.scheduleRetry(familyId, mealId, scheduleId)
                }
            } else {
                // Bozulmaz zincir: aynı saatin ertesi günkü alarmı.
                scheduler.scheduleNextDay(familyId, scheduleId)
                // İlk tetiklemeden sonra tekrarlı hatırlatmayı başlat.
                if (!alreadyFed && notificationsEnabled) {
                    scheduler.scheduleRetry(familyId, mealId, scheduleId)
                }
            }
        }
    }

    companion object {
        const val EXTRA_SCHEDULE_ID = "schedule_id"
    }
}
