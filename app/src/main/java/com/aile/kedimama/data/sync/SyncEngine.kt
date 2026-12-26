package com.aile.kedimama.data.sync

import com.aile.kedimama.core.AppException
import com.aile.kedimama.core.Clock
import com.aile.kedimama.di.IoDispatcher
import com.aile.kedimama.data.local.AckDao
import com.aile.kedimama.data.local.AckEntity
import com.aile.kedimama.data.local.FamilyDao
import com.aile.kedimama.data.local.MealDao
import com.aile.kedimama.data.local.OutboxDao
import com.aile.kedimama.data.local.OutboxEntity
import com.aile.kedimama.data.model.OutboxType
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.remote.MarkResult
import com.aile.kedimama.data.remote.MealsRemote
import com.aile.kedimama.data.remote.PushRelay
import com.aile.kedimama.data.remote.UndoResult
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Kuyruk boşaltma sonucu (UI mesaj üretimi için). */
data class FlushReport(
    val applied: Int = 0,
    val conflicts: List<String> = emptyList(),
    val failed: AppException? = null,
    val notConfigured: Boolean = false,
    val hadPending: Boolean = false,
) {
    val success: Boolean get() = failed == null
}

/**
 * Kalıcı işlem kuyruğu (outbox) motoru.
 *
 * 1. Mutasyon önce [submit] ile sıraya eklenir (kalıcı; süreç ölürse bile kalır).
 * 2. Ağ uygunsa [flush] hemen çalışır; değilse WorkManager bağlantı gelince çağırır.
 * 3. Eşzamanlı iki cihaz aynı öğünü işaretlerse ilk yazan kazanır; ikincisi
 *    [AppException.AlreadyFed] alır, kuyruktan çıkarılır ve sunucudan uzlaştırılır.
 */
@Singleton
class SyncEngine @Inject constructor(
    private val holder: FirebaseHolder,
    private val mealsRemote: MealsRemote,
    private val pushRelay: PushRelay,
    private val mealDao: MealDao,
    private val outboxDao: OutboxDao,
    private val ackDao: AckDao,
    private val familyDao: FamilyDao,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /** Aynı outbox satırının iki işçi tarafından birden uygulanmasını engeller. */
    private val flushMutex = Mutex()

    suspend fun submit(
        type: OutboxType,
        familyId: String,
        mealId: String,
        actorUid: String,
        actorName: String,
        opId: String = UUID.randomUUID().toString(),
    ) {
        outboxDao.insert(
            OutboxEntity(
                opId = opId,
                type = type.name,
                familyId = familyId,
                mealId = mealId,
                actorUid = actorUid,
                actorName = actorName,
                createdAt = clock.now().toEpochMilli(),
            )
        )
    }

    suspend fun flush(): FlushReport = flushMutex.withLock {
        withContext(io) {
            if (!holder.isConfigured) {
                return@withContext FlushReport(notConfigured = true)
            }
            reconcileStalePending()
            val ops = outboxDao.all()
            if (ops.isEmpty()) return@withContext FlushReport()
            var applied = 0
            val conflicts = mutableListOf<String>()
            var failed: AppException? = null

            for (op in ops) {
                try {
                    when (OutboxType.fromWire(op.type)) {
                        OutboxType.MARK_FED -> applyMarkFed(op)
                        OutboxType.UNDO_FED -> applyUndoFed(op)
                        OutboxType.ACK -> applyAck(op)
                        null -> Unit
                    }
                    outboxDao.delete(op.opId)
                    applied++
                } catch (e: AppException.AlreadyFed) {
                    // Kazanan sunucudur: kuyruktan çıkar, gerçek değerleri yaz.
                    outboxDao.delete(op.opId)
                    conflicts += e.byName
                    hydrateFromServer(op)
                } catch (e: AppException) {
                    outboxDao.markFailed(op.opId, e.message)
                    if (e is AppException.Network) {
                        failed = e
                        break // siparişi korumak için dur
                    }
                    if (e is AppException.Permission) {
                        // Yetki yoksa kuyruğu tıkamamak için düşürürüz; ancak yerel
                        // "senkronize edilmedi" bayrağını takılı bırakmayız. Sunucudaki
                        // doğru değeri çekip bayrağı temizleyerek tutarlı hale getiririz.
                        outboxDao.delete(op.opId)
                        runCatching {
                            hydrateFromServer(op)
                            mealDao.setPendingSync(op.mealId, false)
                        }
                        failed = e
                        break
                    }
                    failed = e
                    break
                } catch (e: FirebaseFirestoreException) {
                    outboxDao.markFailed(op.opId, e.message)
                    if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                        failed = AppException.Network(e)
                        break
                    }
                    failed = AppException.Unknown(e.message, e)
                    break
                } catch (e: Exception) {
                    outboxDao.markFailed(op.opId, e.message)
                    failed = AppException.Unknown(e.message, e)
                    break
                }
            }
            FlushReport(
                applied = applied,
                conflicts = conflicts,
                failed = failed,
                hadPending = true,
            )
        }
    }

    suspend fun hasPending(): Boolean = outboxDao.count() > 0

    suspend fun pendingCount(): Int = outboxDao.count()

    /**
     * Yerelde "senkronize edilmedi" (pendingSync) işaretli olup kuyrukta karşılık gelen
     * işlemi kalmamış öğünleri onarır. Örneğin eski bir sürümde yetki hatası nedeniyle
     * işlem kuyruktan düşürülüp bayrak takılı kalmışsa, "verildi" durumu yeniden gönderilir.
     */
    private suspend fun reconcileStalePending() {
        val stale = mealDao.pendingSyncMeals()
        if (stale.isEmpty()) return
        for (meal in stale) {
            val hasMark = outboxDao.find(meal.id, OutboxType.MARK_FED.name) != null
            val hasUndo = outboxDao.find(meal.id, OutboxType.UNDO_FED.name) != null
            when {
                meal.status == "FED" && !hasMark -> {
                    val uid = meal.fedByUid ?: continue
                    outboxDao.insert(
                        OutboxEntity(
                            opId = UUID.randomUUID().toString(),
                            type = OutboxType.MARK_FED.name,
                            familyId = meal.familyId,
                            mealId = meal.id,
                            actorUid = uid,
                            actorName = meal.fedByName ?: "Üye",
                            createdAt = clock.now().toEpochMilli(),
                        )
                    )
                }
                meal.status != "FED" && !hasUndo -> {
                    // Geri alma aktörü belirsiz; sunucu doğrusu kabul edilip bayrak temizlenir.
                    mealDao.setPendingSync(meal.id, false)
                }
            }
        }
    }

    private suspend fun applyMarkFed(op: OutboxEntity) {
        val meal = mealDao.get(op.mealId) ?: return
        val result = mealsRemote.markFed(
            familyId = op.familyId,
            mealId = op.mealId,
            date = meal.date,
            scheduleId = meal.scheduleId,
            plannedAtMillis = meal.plannedAt,
            actorUid = op.actorUid,
            actorName = op.actorName,
            opId = op.opId,
        )
        when (result) {
            is MarkResult.AlreadyFed -> throw AppException.AlreadyFed(result.byName)
            is MarkResult.Success -> {
                val now = clock.now().toEpochMilli()
                mealDao.updateFedState(
                    id = op.mealId,
                    status = "FED",
                    fedByUid = op.actorUid,
                    fedByName = op.actorName,
                    fedAt = now,
                    updatedAt = now,
                    pendingSync = false,
                )
                // Diğer aile üyelerine push (en iyi çaba; başarısızlık işlemi etkilemez).
                pushRelay.relay(
                    familyId = op.familyId,
                    type = PushRelay.TYPE_MEAL_FED,
                    mealId = op.mealId,
                    actorUid = op.actorUid,
                    actorName = op.actorName,
                    plannedAtMillis = meal.plannedAt,
                    opId = op.opId,
                )
            }
        }
    }

    private suspend fun applyUndoFed(op: OutboxEntity) {
        val family = familyDao.get(op.familyId)
        val isOwner = family?.ownerUid?.let { it == op.actorUid } ?: false
        val result = mealsRemote.undoFed(
            familyId = op.familyId,
            mealId = op.mealId,
            actorUid = op.actorUid,
            actorName = op.actorName,
            isOwner = isOwner,
            opId = op.opId,
        )
        when (result) {
            is UndoResult.Success -> {
                val now = clock.now().toEpochMilli()
                mealDao.updateFedState(
                    id = op.mealId,
                    status = "PENDING",
                    fedByUid = null,
                    fedByName = null,
                    fedAt = null,
                    updatedAt = now,
                    pendingSync = false,
                )
                // Geri alma olayını diğer aile üyelerine ilet (en iyi çaba).
                pushRelay.relay(
                    familyId = op.familyId,
                    type = PushRelay.TYPE_MEAL_UNDONE,
                    mealId = op.mealId,
                    actorUid = op.actorUid,
                    actorName = op.actorName,
                    plannedAtMillis = mealDao.get(op.mealId)?.plannedAt ?: 0L,
                    opId = op.opId,
                )
            }
            is UndoResult.NotAllowed -> throw AppException.Permission()
            is UndoResult.NothingToUndo -> Unit
        }
    }

    private suspend fun applyAck(op: OutboxEntity) {
        mealsRemote.acknowledge(
            familyId = op.familyId,
            mealId = op.mealId,
            uid = op.actorUid,
            byName = op.actorName,
        )
        val now = clock.now().toEpochMilli()
        ackDao.upsert(AckEntity(mealId = op.mealId, uid = op.actorUid, byName = op.actorName, at = now))
        // Diğer aile üyelerine "gördü" bildirimi (en iyi çaba; işlemi etkilemez).
        pushRelay.relay(
            familyId = op.familyId,
            type = PushRelay.TYPE_MEAL_ACK,
            mealId = op.mealId,
            actorUid = op.actorUid,
            actorName = op.actorName,
            plannedAtMillis = mealDao.get(op.mealId)?.plannedAt ?: 0L,
            opId = op.opId,
        )
    }

    /** Çakışma/permission sonrası sunucu değerini yerel önbelleğe yazar. */
    private suspend fun hydrateFromServer(op: OutboxEntity) {
        val meal = mealsRemote.getMeal(op.familyId, op.mealId) ?: return
        mealDao.upsert(meal)
        val serverAcks = mealsRemote.getAcks(op.familyId, op.mealId, clock.now().toEpochMilli())
        ackDao.clearForMeal(op.mealId)
        serverAcks.forEach { ackDao.upsert(it) }
    }
}