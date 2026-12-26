package com.aile.kedimama.data.repository

import com.aile.kedimama.data.local.AckDao
import com.aile.kedimama.data.local.MealDao
import com.aile.kedimama.data.local.ScheduleDao
import com.aile.kedimama.data.local.ScheduleEntity
import com.aile.kedimama.data.local.toDomain
import com.aile.kedimama.core.Clock
import com.aile.kedimama.core.DayWindow
import com.aile.kedimama.data.model.FeedingSchedule
import com.aile.kedimama.data.prefs.UserPrefs
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.remote.MealsRemote
import com.aile.kedimama.data.remote.ScheduleRemote
import com.aile.kedimama.di.IoDispatcher
import com.aile.kedimama.notify.ReminderScheduler
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Mama saati (hatırlatıcı) yönetimi. Kayıtlar Firestore'a yazılır (bulut),
 * her zaman Room'a işlenir ve yerel alarmlar yeniden kurulur.
 *
 * Bir saat silindiğinde, o saate ait bugün ve gelecekteki öğün kayıtları da
 * (yerel + sunucu) temizlenir; böylece silinen saat ana ekranda öğün olarak kalmaz.
 */
@Singleton
class ScheduleRepository @Inject constructor(
    private val scheduleDao: ScheduleDao,
    private val scheduleRemote: ScheduleRemote,
    private val mealsRemote: MealsRemote,
    private val mealDao: MealDao,
    private val ackDao: AckDao,
    private val holder: FirebaseHolder,
    private val prefs: UserPrefs,
    private val reminderScheduler: ReminderScheduler,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    fun observeSchedules(familyId: String): Flow<List<FeedingSchedule>> =
        scheduleDao.observeForFamily(familyId).map { entities ->
            entities.map { it.toDomain() }.orderedByTime()
        }

    suspend fun saveSchedules(familyId: String, schedules: List<FeedingSchedule>) {
        withContext(io) {
            // Mama saatleri her zaman "mama günü" (04:00) sırasına göre saklanır;
            // böylece yeni eklenen saat, saatine göre doğru konuma yerleşir.
            val ordered = schedules.orderedByTime()
            val entities = ordered.mapIndexed { index, s ->
                ScheduleEntity(
                    id = s.id,
                    familyId = familyId,
                    hour = s.hour,
                    minute = s.minute,
                    label = s.label,
                    enabled = s.enabled,
                    sortOrder = index,
                )
            }
            scheduleDao.upsertAll(entities)
            if (holder.isConfigured) {
                runCatching { scheduleRemote.replaceAll(familyId, ordered) }
            }
            reminderScheduler.rescheduleAll(familyId)
        }
    }

    suspend fun deleteSchedule(familyId: String, scheduleId: String) {
        withContext(io) {
            // İptal için saat bilgisi silinmeden alınır.
            val schedule = scheduleDao.getForFamily(familyId).firstOrNull { it.id == scheduleId }
            scheduleDao.delete(scheduleId)
            // Bu saate ait bugün + gelecekteki öğünleri sil; geçmiş kayıtlar korunur.
            val zone = clock.zone()
            val fromMillis = DayWindow.windowStart(DayWindow.logicalDate(clock.now(), zone), zone)
                .toEpochMilli()
            mealDao.deleteForScheduleFrom(familyId, scheduleId, fromMillis)
            ackDao.deleteOrphanAcks()
            if (holder.isConfigured) {
                runCatching { scheduleRemote.delete(familyId, scheduleId) }
                runCatching { mealsRemote.deleteMealsForSchedule(familyId, scheduleId, fromMillis) }
            }
            schedule?.let { reminderScheduler.cancelSchedule(familyId, it) }
            reminderScheduler.rescheduleAll(familyId)
        }
    }

    suspend fun loadSchedules(familyId: String): List<FeedingSchedule> =
        scheduleDao.getForFamily(familyId).map { it.toDomain() }.orderedByTime()

    suspend fun currentFamilyId(): String? = prefs.familyId.first()
}

/** Mama saatlerini mantıksal gün (04:00 başlangıç) sırasına göre sıralar. */
private fun List<FeedingSchedule>.orderedByTime(): List<FeedingSchedule> =
    sortedBy { DayWindow.orderKey(it.hour, it.minute) }