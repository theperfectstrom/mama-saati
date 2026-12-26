package com.aile.kedimama.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aile.kedimama.core.DayWindow
import com.aile.kedimama.di.AppEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId

/**
 * Periyodik güvenlik ağı:
 *
 * - Bugünün + yarının öğün kayıtlarının var olduğundan emin olur (`ensureDate`).
 * - Tüm mama saati alarmlarını Room'daki son duruma göre yeniden kurar
 *   (kayıp alarmlar, uygulama güncellemesi, kısıtlanmış arka plan durumları).
 *
 * Alarm zinciri normalde her alarm tetiklendiğinde ertesi günü kurar; bu iş,
 * zincirin herhangi bir nedenle kırılması ihtimaline karşı çalışır.
 */
class ReminderRefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val entry = EntryPointAccessors.fromApplication(applicationContext, AppEntryPoint::class.java)
        val familyId = entry.prefs().familyId.first() ?: return Result.success()

        return runCatching {
            val today = DayWindow.logicalDate(Instant.now(), ZoneId.systemDefault())
            entry.mealRepository().ensureDate(familyId, today)
            entry.mealRepository().ensureDate(familyId, today.plusDays(1))
            entry.mealRepository().reconcileScheduleTimes(familyId)
            entry.reminderScheduler().rescheduleAll(familyId)
            Result.success()
        }.getOrElse { Result.retry() }
    }
}