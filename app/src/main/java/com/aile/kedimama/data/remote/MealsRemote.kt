package com.aile.kedimama.data.remote

import com.aile.kedimama.core.AppException
import com.aile.kedimama.data.model.FeedingSchedule
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/** Mama işlemlerinin sunucu sonucu. */
sealed interface MarkResult {
    data object Success : MarkResult
    data class AlreadyFed(val byName: String) : MarkResult
}

sealed interface UndoResult {
    data object Success : UndoResult
    data class NotAllowed(val byName: String?) : UndoResult
    data object NothingToUndo : UndoResult
}

/**
 * Öğün belgeleriyle ilgili **atomik** sunucu işlemleri.
 *
 * Tüm yazmalar `runTransaction` ile yapılır: eşzamanlı iki tıklamada ilk yazan kazanır,
 * ikinci istemci `AlreadyFed` sonucunu alır ve kullanıcıya bilgi gösterilir.
 * Bildirim gönderimi için `notifications/{opId}` belgesi **aynı işlemde** oluşturulur
 * (çift bildirim engeli / idempotency).
 */
@Singleton
class MealsRemote @Inject constructor(
    private val holder: FirebaseHolder,
) {

    private val store get() = holder.firestore

    /**
     * Günün öğün belgelerini (yoksa) oluşturur. Deterministik kimlik sayesinde
     * aynı işlem birden çok cihazda çalışsa bile çakışma olmaz.
     */
    suspend fun ensureDay(familyId: String, date: String, schedules: List<FeedingSchedule>, plannedAtMillis: Map<String, Long>) {
        val db = store ?: return
        if (schedules.isEmpty()) return
        runCatching {
            db.runTransaction { tx ->
                // ÖNEMLİ: Firestore işlemlerinde tüm okumalar tüm yazmalardan ÖNCE
                // yapılmalıdır. Aksi halde (döngü içinde oku-yaz) işlem reddedilir ve
                // çok saatli günlerde öğün belgeleri hiç oluşmaz.
                val refs = schedules.map { it.id to db.document(Paths.meal(familyId, "${date}_${it.id}")) }
                val snaps = refs.map { tx.get(it.second) }
                refs.forEachIndexed { index, (scheduleId, ref) ->
                    if (!snaps[index].exists()) {
                        tx.set(ref, pendingMealPayload(date, scheduleId, plannedAtMillis[scheduleId] ?: 0L))
                    }
                }
                null
            }.await()
        }.onFailure {
            android.util.Log.w("MealSync", "ensureDay($date) başarısız", it)
        }
    }

    /** Yeni öğün belgesinin (PENDING) sunucu alanları. */
    private fun pendingMealPayload(date: String, scheduleId: String, plannedAtMillis: Long): Map<String, Any?> = mapOf(
        "date" to date,
        "scheduleId" to scheduleId,
        "plannedAt" to Timestamp(Date(plannedAtMillis)),
        "status" to "PENDING",
        "fedByUid" to null,
        "fedByName" to null,
        "fedAt" to null,
        "acks" to emptyMap<String, Any>(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    /**
     * Öğün belgesi sunucuda yoksa (ör. cihaz çevrimdışıyken oluşturulmuşsa) önce
     * PENDING olarak oluşturur. Böylece "mama verildi" yazımı, güvenlik kuralının
     * izin verdiği bir **güncelleme** olur; FED olarak doğrudan oluşturma kuralca
     * yasak olduğundan bu adım olmadan işaretleme sunucuda reddediliyordu.
     */
    private suspend fun ensureMealDocExists(
        db: FirebaseFirestore,
        ref: DocumentReference,
        date: String,
        scheduleId: String,
        plannedAtMillis: Long,
    ) {
        db.runTransaction { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) {
                tx.set(ref, pendingMealPayload(date, scheduleId, plannedAtMillis))
            }
            null
        }.await()
    }

    suspend fun markFed(
        familyId: String,
        mealId: String,
        date: String,
        scheduleId: String,
        plannedAtMillis: Long,
        actorUid: String,
        actorName: String,
        opId: String,
    ): MarkResult {
        val db = store ?: throw AppException.NotConfigured()
        val ref = db.document(Paths.meal(familyId, mealId))
        return try {
            // Belge sunucuda yoksa önce PENDING olarak oluştur; böylece "verildi"
            // geçişi güvenlik kuralının izin verdiği bir güncelleme olur.
            ensureMealDocExists(db, ref, date, scheduleId, plannedAtMillis)
            db.runTransaction { tx ->
                val snap = tx.get(ref)
                if (snap.exists() && snap.getString("status") == "FED") {
                    val by = snap.getString("fedByName") ?: "başka bir aile üyesi"
                    return@runTransaction MarkResult.AlreadyFed(by)
                }
                tx.set(
                    ref,
                    mapOf(
                        "date" to date,
                        "scheduleId" to scheduleId,
                        "plannedAt" to Timestamp(Date(plannedAtMillis)),
                        "status" to "FED",
                        "fedByUid" to actorUid,
                        "fedByName" to actorName,
                        "fedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "fedOpId" to opId,
                        "acks" to emptyMap<String, Any>(),
                    ),
                    SetOptions.merge(),
                )
                // Bildirim defteri: opId kimlikli belge. Cloud Function yalnızca
                // oluşturulduğunda tetiklenir ve göndermeden önce sent=true işaretler.
                tx.set(
                    db.document(Paths.notification(familyId, opId)),
                    mapOf(
                        "type" to "MEAL_FED",
                        "mealId" to mealId,
                        "date" to date,
                        "scheduleId" to scheduleId,
                        "plannedAt" to Timestamp(Date(plannedAtMillis)),
                        "actorUid" to actorUid,
                        "actorName" to actorName,
                        "sent" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                    SetOptions.merge(),
                )
                MarkResult.Success
            }.await()
        } catch (e: Exception) {
            throw e.toDataException()
        }
    }

    suspend fun undoFed(
        familyId: String,
        mealId: String,
        actorUid: String,
        actorName: String,
        isOwner: Boolean,
        opId: String,
    ): UndoResult {
        val db = store ?: throw AppException.NotConfigured()
        val ref = db.document(Paths.meal(familyId, mealId))
        return try {
            db.runTransaction { tx ->
                val snap = tx.get(ref)
                if (!snap.exists() || snap.getString("status") != "FED") {
                    return@runTransaction UndoResult.NothingToUndo
                }
                val fedByUid = snap.getString("fedByUid")
                val fedByName = snap.getString("fedByName")
                if (!isOwner && fedByUid != actorUid) {
                    return@runTransaction UndoResult.NotAllowed(fedByName)
                }
                tx.set(
                    ref,
                    mapOf(
                        "status" to "PENDING",
                        "fedByUid" to null,
                        "fedByName" to null,
                        "fedAt" to null,
                        "fedOpId" to null,
                        "undoneByUid" to actorUid,
                        "undoneByName" to actorName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                    SetOptions.merge(),
                )
                tx.set(
                    db.document(Paths.notification(familyId, opId)),
                    mapOf(
                        "type" to "MEAL_UNDONE",
                        "mealId" to mealId,
                        "actorUid" to actorUid,
                        "actorName" to actorName,
                        "sent" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                    SetOptions.merge(),
                )
                UndoResult.Success
            }.await()
        } catch (e: Exception) {
            throw e.toDataException()
        }
    }

    /**
     * "Gördüm / OK" onayı. Mama durumunu **değiştirmez**; yalnızca kendi
     * `acks.<uid>` alanını yazar (güvenlik kuralı da bunu zorunlu kılar).
     */
    suspend fun acknowledge(familyId: String, mealId: String, uid: String, byName: String) {
        val db = store ?: throw AppException.NotConfigured()
        val ref = db.document(Paths.meal(familyId, mealId))
        val payload = mapOf("byName" to byName, "at" to Timestamp.now())
        try {
            ref.update("acks.$uid", payload).await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                ref.set(mapOf("acks" to mapOf(uid to payload)), SetOptions.merge()).await()
            } else {
                throw e.toDataException()
            }
        }
    }

    /** Tek bir öğünü sunucudan çeker (uzlaştırma/çakışma senaryoları için). */
    suspend fun getMeal(familyId: String, mealId: String): com.aile.kedimama.data.local.MealEntity? {
        val db = store ?: return null
        return runCatching {
            val snap = db.document(Paths.meal(familyId, mealId)).get().await()
            if (!snap.exists()) null else snap.toMealEntity(familyId)
        }.getOrNull()
    }

    /** Öğünün onay haritasını sunucudan çeker. */
    suspend fun getAcks(
        familyId: String,
        mealId: String,
        nowMillis: Long,
    ): List<com.aile.kedimama.data.local.AckEntity> {
        val db = store ?: return emptyList()
        return runCatching {
            val snap = db.document(Paths.meal(familyId, mealId)).get().await()
            if (!snap.exists()) emptyList()
            else snap.toAckEntities(mealId, nowMillis)
        }.getOrElse { emptyList() }
    }

    /** Bekleyen bir öğünün planlanan saatini günceller (mama saati düzenlemesi). */
    suspend fun updatePlannedAt(familyId: String, mealId: String, plannedAtMillis: Long) {
        val db = store ?: return
        runCatching {
            db.document(Paths.meal(familyId, mealId))
                .update(
                    "plannedAt", Timestamp(Date(plannedAtMillis)),
                    "updatedAt", FieldValue.serverTimestamp(),
                )
                .await()
        }
    }

    /** Silinen mama saatine ait bugün/gelecek öğünleri sunucudan siler (geçmiş korunur). */
    suspend fun deleteMealsForSchedule(familyId: String, scheduleId: String, fromMillis: Long) {
        val db = store ?: return
        runCatching {
            val docs = db.collection(Paths.meals(familyId))
                .whereEqualTo("scheduleId", scheduleId)
                .get()
                .await()
            for (doc in docs.documents) {
                val planned = doc.getTimestamp("plannedAt")?.toDate()?.time ?: continue
                if (planned >= fromMillis) {
                    runCatching { doc.reference.delete().await() }
                }
            }
        }
    }

    private fun Exception.toDataException(): AppException = when (this) {
        is AppException -> this
        is FirebaseFirestoreException -> when (code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> AppException.Permission()
            FirebaseFirestoreException.Code.UNAVAILABLE -> AppException.Network(this)
            FirebaseFirestoreException.Code.NOT_FOUND -> AppException.NotFound()
            else -> AppException.Unknown(message, this)
        }
        else -> AppException.Unknown(message, this)
    }
}
