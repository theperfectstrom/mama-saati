package com.aile.kedimama.data.remote

import com.aile.kedimama.core.AppException
import com.aile.kedimama.data.model.FeedingSchedule
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Firestore mama saati belgesini domaine çevirir. */
private fun com.google.firebase.firestore.DocumentSnapshot.toFeedingSchedule(): FeedingSchedule? {
    val hour = getLong("hour") ?: return null
    return FeedingSchedule(
        id = id,
        hour = hour.toInt(),
        minute = (getLong("minute") ?: 0L).toInt(),
        label = getString("label").orEmpty(),
        enabled = getBoolean("enabled") ?: true,
        sortOrder = (getLong("sortOrder") ?: 0L).toInt(),
    )
}

/** Mama saatlerinin sunucuya yazımı (yeni ekleme, güncelleme, silme, sıralama). */
@Singleton
class ScheduleRemote @Inject constructor(
    private val holder: FirebaseHolder,
) {

    /**
     * Sunucudaki mama saatlerini okur. Açılışta yerel kayıtların buluta
     * geri yüklenmesi (bootstrap) gerekip gerekmediğine karar vermek için kullanılır.
     */
    suspend fun fetchAll(familyId: String): List<FeedingSchedule> {
        val db = holder.firestore ?: return emptyList()
        return runCatching {
            db.collection(Paths.schedules(familyId)).get().await()
                .documents.mapNotNull { it.toFeedingSchedule() }
        }.getOrElse { emptyList() }
    }

    /**
     * Ailenin tüm mama saatlerini atomik batch ile yazar (replace-all).
     * Deterministik scheduleId'ler (`"sched_<n>_" + hour/min`) kullanılır; iki cihaz
     * aynı anda kaydederken çakışma olmaz.
     */
    suspend fun replaceAll(familyId: String, schedules: List<FeedingSchedule>) {
        val db = holder.firestore ?: throw AppException.NotConfigured()
        val col = db.collection(Paths.schedules(familyId))
        try {
            db.runBatch { batch ->
                schedules.forEachIndexed { index, schedule ->
                    batch.set(
                        col.document(schedule.id),
                        mapOf(
                            "hour" to schedule.hour,
                            "minute" to schedule.minute,
                            "label" to schedule.label,
                            "enabled" to schedule.enabled,
                            "sortOrder" to index,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                        SetOptions.merge(),
                    )
                }
            }.await()
        } catch (e: Exception) {
            throw e.toDataException()
        }
    }

    suspend fun delete(familyId: String, scheduleId: String) {
        val db = holder.firestore ?: throw AppException.NotConfigured()
        try {
            db.document(Paths.schedule(familyId, scheduleId)).delete().await()
        } catch (e: Exception) {
            throw e.toDataException()
        }
    }

    private fun Exception.toDataException(): AppException = when (this) {
        is com.google.firebase.firestore.FirebaseFirestoreException -> when (code) {
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED -> AppException.Permission()
            com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE -> AppException.Network(this)
            else -> AppException.Unknown(message, this)
        }
        else -> AppException.Unknown(message, this)
    }
}