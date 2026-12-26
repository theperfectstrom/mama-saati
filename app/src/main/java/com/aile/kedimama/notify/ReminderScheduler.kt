package com.aile.kedimama.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.aile.kedimama.core.Clock
import com.aile.kedimama.core.DayWindow
import com.aile.kedimama.core.TimeFormat
import com.aile.kedimama.data.local.ScheduleDao
import com.aile.kedimama.data.local.ScheduleEntity
import com.aile.kedimama.data.model.Meal
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Uygulama içi mama hatırlatıcıları (AlarmManager ile kesin/izin verilen alarmlar).
 *
 * - Her etkin mama saati için **bir sonraki** tetikleme (en fazla 2 gün ileri) kurulur.
 * - Alarm tetiklendiğinde [AlarmReceiver] ertesi günü yeniden kurar (bozulmaz zincir).
 * - Öğün "mama verildi" olarak işaretlenmezse, verilene kadar **5 dakikada bir**
 *   tekrar hatırlatılır ([scheduleRetry]); bu tekrarlar öğün verilince veya mama
 *   saati silinince/devre dışı kalınca durur.
 * - Erken saatler (00:00–03:59) o gecenin sonuna ait sayılır (bkz. [DayWindow]);
 *   böylece "00:00 gece yatış maması" akşam eklenince gecikmiş görünmez.
 * - Cihaz her yeniden başladığında [RescheduleReceiver] alarmları yeniden kurar.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val scheduleDao: ScheduleDao,
    private val clock: Clock,
) {

    companion object {
        /** Öğün verilene kadar kaç dakikada bir hatırlatılır. */
        const val RETRY_MINUTES = 5L

        /** Tekrarlı hatırlatma alarmlarının ayırt edici action'ı. */
        const val ACTION_RETRY = "com.aile.kedimama.action.REMINDER_RETRY"
    }

    private val alarmManager: AlarmManager?
        get() = context.getSystemService(AlarmManager::class.java)

    /** Tüm etkin saatlerin bir sonraki alarmını kurar; devre dışılarınkini iptal eder. */
    suspend fun rescheduleAll(familyId: String) {
        scheduleFor(familyId, scheduleDao.getForFamily(familyId))
    }

    suspend fun scheduleFor(familyId: String, schedules: List<ScheduleEntity>) {
        val now = clock.now()
        val zone = clock.zone()
        schedules.forEach { schedule ->
            if (schedule.enabled) {
                scheduleNextOccurrence(familyId, schedule, now, zone)
            } else {
                cancelSchedule(familyId, schedule)
            }
        }
    }

    /** Bir sonraki tetiklemeyi (bugünden itibaren en fazla 2 gün ileri) kurar. */
    private fun scheduleNextOccurrence(
        familyId: String,
        schedule: ScheduleEntity,
        now: Instant,
        zone: ZoneId,
    ) {
        val base = DayWindow.logicalDate(now, zone)
        for (offset in 0..2) {
            val logical = base.plusDays(offset.toLong())
            val occurrence = DayWindow.occurrenceDate(logical, schedule.hour)
            val trigger = TimeFormat.toInstant(occurrence, schedule.hour, schedule.minute, zone)
            if (trigger.isAfter(now)) {
                setAlarm(familyId, schedule, occurrence, trigger.toEpochMilli())
                return
            }
        }
    }

    /** Alarm tetiklendikten sonra aynı saatin bir sonraki tetiklemesini kurar. */
    suspend fun scheduleNextDay(familyId: String, scheduleId: String) {
        val schedule = scheduleDao.getForFamily(familyId).firstOrNull { it.id == scheduleId } ?: return
        if (!schedule.enabled) return
        scheduleNextOccurrence(familyId, schedule, clock.now(), clock.zone())
    }

    /** Öğün "mama verildi" olana kadar 5 dk sonra tekrar hatırlatmak için alarm kurar. */
    fun scheduleRetry(familyId: String, mealId: String, scheduleId: String) {
        val triggerAt = clock.now().plusSeconds(RETRY_MINUTES * 60).toEpochMilli()
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_RETRY
            putExtra(NotificationHelper.EXTRA_FAMILY_ID, familyId)
            putExtra(NotificationHelper.EXTRA_MEAL_ID, mealId)
            putExtra(AlarmReceiver.EXTRA_SCHEDULE_ID, scheduleId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            retryId(familyId, mealId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        set(pi, triggerAt)
    }

    /** Tekrarlı hatırlatmayı iptal eder (öğün verildi). */
    fun cancelRetry(familyId: String, mealId: String) {
        val am = alarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            retryId(familyId, mealId),
            Intent(context, AlarmReceiver::class.java).apply { action = ACTION_RETRY },
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        runCatching { am.cancel(pi) }
    }

    /** Bir mama saatinin kalan tüm alarmlarını (tetikleme + tekrar) iptal eder. */
    fun cancelSchedule(familyId: String, schedule: ScheduleEntity) {
        val am = alarmManager ?: return
        val base = DayWindow.logicalDate(clock.now(), clock.zone())
        for (offset in 0..2) {
            val logical = base.plusDays(offset.toLong())
            val occurrence = DayWindow.occurrenceDate(logical, schedule.hour)
            val mealId = Meal.idFor(occurrence, schedule.id)
            val candidates = listOf(
                PendingIntent.getBroadcast(
                    context,
                    stableAlarmId(familyId, mealId),
                    Intent(context, AlarmReceiver::class.java),
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
                ),
                PendingIntent.getBroadcast(
                    context,
                    retryId(familyId, mealId),
                    Intent(context, AlarmReceiver::class.java).apply { action = ACTION_RETRY },
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            candidates.forEach { pi -> if (pi != null) runCatching { am.cancel(pi) } }
        }
    }

    private fun setAlarm(
        familyId: String,
        schedule: ScheduleEntity,
        occurrenceDate: java.time.LocalDate,
        triggerAtMillis: Long,
    ) {
        val mealId = Meal.idFor(occurrenceDate, schedule.id)
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(NotificationHelper.EXTRA_FAMILY_ID, familyId)
            putExtra(NotificationHelper.EXTRA_MEAL_ID, mealId)
            putExtra(AlarmReceiver.EXTRA_SCHEDULE_ID, schedule.id)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            stableAlarmId(familyId, mealId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        set(pi, triggerAtMillis)
    }

    private fun set(pi: PendingIntent, triggerAtMillis: Long) {
        val am = alarmManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
            // Kesin alarm izni yoksa izin verilen (yaklaşık) alarm kurulur.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    /** Tetikleme alarmının kararlı kimliği. */
    fun stableAlarmId(familyId: String, mealId: String): Int =
        NotificationHelper.stableId("alarm", familyId, mealId)

    private fun retryId(familyId: String, mealId: String): Int =
        NotificationHelper.stableId("retry", familyId, mealId)
}
