package com.aile.kedimama.data.repository

import com.aile.kedimama.core.AppException
import com.aile.kedimama.core.Clock
import com.aile.kedimama.core.DayWindow
import com.aile.kedimama.core.TimeFormat
import com.aile.kedimama.core.toUserMessage
import com.aile.kedimama.data.local.AckDao
import com.aile.kedimama.data.local.MealDao
import com.aile.kedimama.data.local.MemberDao
import com.aile.kedimama.data.local.OutboxDao
import com.aile.kedimama.data.local.ScheduleDao
import com.aile.kedimama.data.local.toDomain
import com.aile.kedimama.data.local.toEntity
import com.aile.kedimama.data.model.AckStatusRow
import com.aile.kedimama.data.model.FeedingSchedule
import com.aile.kedimama.data.model.Meal
import com.aile.kedimama.data.model.MealStatus
import com.aile.kedimama.data.model.MealWithAcks
import com.aile.kedimama.data.model.OutboxType
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.remote.MealsRemote
import com.aile.kedimama.data.sync.SyncEngine
import com.aile.kedimama.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Bir kullanıcı işleminin sonucu (UI mesajı için). */
sealed interface ActionOutcome {
    val message: String

    data class Applied(override val message: String) : ActionOutcome
    data class Conflict(override val message: String) : ActionOutcome
    data class PendingSync(override val message: String) : ActionOutcome
    data class Error(override val message: String) : ActionOutcome
}

/**
 * Öğün yaşam döngüsü: bugünün öğünlerini sağla, "mama verildi" işaretle,
 * geri al, OK ver. Tüm mutasyonlar önce yerel (Room) sonra outbox üzerinden
 * sunucuya gider; çevrimdışıysa işlem kuyrukta kalır.
 */
@Singleton
class MealRepository @Inject constructor(
    private val mealDao: MealDao,
    private val ackDao: AckDao,
    private val memberDao: MemberDao,
    private val scheduleDao: ScheduleDao,
    private val outboxDao: OutboxDao,
    private val syncEngine: SyncEngine,
    private val mealsRemote: MealsRemote,
    private val holder: FirebaseHolder,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /** Belirli bir tarih için öğünler + onaylar. */
    fun observeMealsForDate(familyId: String, date: LocalDate): Flow<List<MealWithAcks>> =
        mealDao.observeForDate(familyId, date.toString()).flatMapLatest { meals ->
            val ids = meals.map { it.id }
            if (ids.isEmpty()) {
                flowOf(emptyList())
            } else {
                // İki akış: öğün listesi (dış flatMapLatest) + onaylar (map).
                ackDao.observeForMeals(ids).map { acks ->
                    meals.map { entity ->
                        val meal = entity.toDomain()
                        MealWithAcks(
                            meal = meal,
                            acks = acks.filter { it.mealId == meal.id }.map { it.toDomain() },
                        )
                    }
                }
            }
        }

    /** Tek öğün + onaylar. */
    fun observeMeal(mealId: String): Flow<MealWithAcks?> =
        combine(mealDao.observe(mealId), ackDao.observeForMeal(mealId)) { entity, ackEntities ->
            if (entity == null) null
            else MealWithAcks(entity.toDomain(), ackEntities.map { it.toDomain() })
        }

    /** Belirli bir zaman penceresindeki öğünler + onaylar (mantıksal gün görünümü). */
    fun observeMealsInWindow(familyId: String, from: Instant, to: Instant): Flow<List<MealWithAcks>> =
        mealDao.observeRange(familyId, from.toEpochMilli(), to.toEpochMilli()).flatMapLatest { meals ->
            val ids = meals.map { it.id }
            if (ids.isEmpty()) {
                flowOf(emptyList())
            } else {
                ackDao.observeForMeals(ids).map { acks ->
                    meals.map { entity ->
                        val meal = entity.toDomain()
                        MealWithAcks(
                            meal = meal,
                            acks = acks.filter { it.mealId == meal.id }.map { it.toDomain() },
                        )
                    }
                }
            }
        }

    /**
     * Bir mama saati düzenlendiğinde (saat/dakika değişince), o saate ait **bugün ve
     * gelecekteki, henüz verilmemiş** öğünlerin planlanan saatini yeni saate göre
     * günceller (yerel + sunucu). Verilmiş (FED) öğünler tarihsel kayıt olarak korunur.
     *
     * Öğünün `date` alanı zaten gerçek takvim günüdür (erken saatler ertesi güne düşer);
     * bu yüzden yeni planlanan zaman `date + yeni saat` olarak yeniden hesaplanır ve öğün
     * kimliği/günü değişmez. Böylece ana ekranda eski saatli "hayalet" öğün kalmaz ve
     * hatırlatıcılar doğru öğüne bağlanır (yanlış öğün yüzünden bildirimin susması önlenir).
     */
    suspend fun applyScheduleChange(familyId: String, schedule: FeedingSchedule) {
        withContext(io) {
            val zone = clock.zone()
            val today = DayWindow.logicalDate(clock.now(), zone)
            val now = clock.now().toEpochMilli()
            reconcileSchedule(familyId, schedule, today, now, zone)
        }
    }

    /**
     * Tüm mama saatleri için, o saate ait bugün ve gelecekteki **verilmemiş** öğünlerin
     * planlanan saatini güncel saate göre onarır. Açılışta bir kez çağrılır; böylece
     * daha önce bozulmuş (eski saatli kalmış) öğünler de kendini toparlar.
     */
    suspend fun reconcileScheduleTimes(familyId: String) = withContext(io) {
        val zone = clock.zone()
        val today = DayWindow.logicalDate(clock.now(), zone)
        val now = clock.now().toEpochMilli()
        scheduleDao.getForFamily(familyId).map { it.toDomain() }.forEach { schedule ->
            reconcileSchedule(familyId, schedule, today, now, zone)
        }
    }

    /**
     * Tek bir saatin, bugün ve gelecekteki verilmemiş öğünlerinin planlanan saatini
     * yeniden hesaplar (yerel + sunucu). Öğünün `date` alanı gerçek takvim günü olduğundan
     * yeni zaman `date + yeni saat` ile bulunur; öğün kimliği/günü değişmez.
     */
    private suspend fun reconcileSchedule(
        familyId: String,
        schedule: FeedingSchedule,
        today: LocalDate,
        now: Long,
        zone: ZoneId,
    ) {
        val upcoming = mealDao.getUpcomingForSchedule(
            familyId = familyId,
            scheduleId = schedule.id,
            fromDate = today.toString(),
            fedStatus = MealStatus.FED.name,
        )
        for (meal in upcoming) {
            val occurrence = LocalDate.parse(meal.date)
            val plannedAt = TimeFormat.toInstant(occurrence, schedule.hour, schedule.minute, zone)
                .toEpochMilli()
            if (meal.plannedAt == plannedAt) continue
            mealDao.updatePlannedAt(meal.id, plannedAt, now)
            if (holder.isConfigured) {
                runCatching { mealsRemote.updatePlannedAt(familyId, meal.id, plannedAt) }
            }
        }
    }

    /** Bugünün öğünlerini (yoksa oluşturur). */
    suspend fun ensureToday(familyId: String) {
        ensureDate(familyId, DayWindow.logicalDate(clock.now(), clock.zone()))
    }

    /** Bugünün ve yarının öğünlerini (yoksa oluşturur). */
    suspend fun ensureTodayAndTomorrow(familyId: String) {
        val today = DayWindow.logicalDate(clock.now(), clock.zone())
        ensureDate(familyId, today)
        ensureDate(familyId, today.plusDays(1))
    }

    /**
     * Verilen tarih için her etkin mama saatinin öğün kaydını (yoksa) oluşturur.
     * Bulut modunda deterministik kimlikle sunucuya da yazar (idempotent).
     */
    suspend fun ensureDate(familyId: String, date: LocalDate) {
        withContext(io) {
            val zone = clock.zone()
            val schedules = scheduleDao.getForFamily(familyId).map { it.toDomain() }
            // (gerçek takvim günü) -> bu güne düşen (saat, planlanan zaman) üçlüleri.
            val ensured = mutableListOf<Triple<LocalDate, FeedingSchedule, Long>>()

            for (schedule in schedules.filter { it.enabled }) {
                // Erken saatler (00:00–03:59) o gecenin sonuna (ertesi takvim gününe) aittir.
                val occurrence = DayWindow.occurrenceDate(date, schedule.hour)
                val mealId = Meal.idFor(occurrence, schedule.id)
                val existing = mealDao.get(mealId)
                val plannedAtMillis = existing?.plannedAt
                    ?: TimeFormat.toInstant(occurrence, schedule.hour, schedule.minute, zone).toEpochMilli()
                if (existing == null) {
                    val meal = Meal(
                        id = mealId,
                        familyId = familyId,
                        date = occurrence,
                        scheduleId = schedule.id,
                        plannedAt = Instant.ofEpochMilli(plannedAtMillis),
                        status = MealStatus.PENDING,
                        fedByUid = null,
                        fedByName = null,
                        fedAt = null,
                    )
                    mealDao.insertIgnore(meal.toEntity())
                }
                ensured.add(Triple(occurrence, schedule, plannedAtMillis))
            }

            if (holder.isConfigured && ensured.isNotEmpty()) {
                // Yerelde zaten var olsalar BİLE sunucu belgelerini (idempotent) sağlarız:
                // daha önce çevrimdışı/erken oluşturulmuş ve buluta yazılamamış öğünler onarılır.
                ensured.groupBy { it.first }.forEach { (occDate, group) ->
                    runCatching {
                        mealsRemote.ensureDay(
                            familyId = familyId,
                            date = occDate.toString(),
                            schedules = group.map { it.second },
                            plannedAtMillis = group.associate { it.second.id to it.third },
                        )
                    }.onFailure {
                        android.util.Log.w("MealSync", "ensureDay($occDate) başarısız", it)
                    }
                }
            }
        }
    }

    /**
     * Var olmayan (silinmiş) mama saatlerine ait — geçmiş dahil — öğünleri ve
     * artık kalmış onay kayıtlarını temizler. Açılışta bir kez çağrılır.
     */
    suspend fun cleanupOrphanMeals(familyId: String) = withContext(io) {
        val keepIds = scheduleDao.getForFamily(familyId).map { it.id }
        if (keepIds.isEmpty()) return@withContext
        mealDao.deleteOrphanMeals(familyId, 0L, keepIds)
        ackDao.deleteOrphanAcks()
    }

    /** "MAMA VERİLDİ" işlemi. */
    suspend fun markFed(
        familyId: String,
        mealId: String,
        actor: Identity,
    ): ActionOutcome = withContext(io) {
        val mealEntity = mealDao.get(mealId)
            ?: return@withContext ActionOutcome.Error("Öğün bulunamadı.")
        if (mealEntity.status == MealStatus.FED.name) {
            return@withContext ActionOutcome.Conflict(
                "Bu öğün ${mealEntity.fedByName ?: "bir aile üyesi"} tarafından zaten mama verildi olarak işaretlenmiş."
            )
        }
        val now = clock.now().toEpochMilli()
        mealDao.updateFedState(
            id = mealId,
            status = MealStatus.FED.name,
            fedByUid = actor.uid,
            fedByName = actor.displayName,
            fedAt = now,
            updatedAt = now,
            pendingSync = true,
        )
        syncEngine.submit(OutboxType.MARK_FED, familyId, mealId, actor.uid, actor.displayName)
        val report = syncEngine.flush()
        when {
            report.failed is AppException.Network || report.notConfigured ->
                ActionOutcome.PendingSync(
                    "Mama verildi olarak işaretlendi (senkronize edilmedi). İnternet gelince otomatik tamamlanacak."
                )
            report.failed != null -> ActionOutcome.Error(report.failed.toUserMessage())
            report.conflicts.isNotEmpty() ->
                ActionOutcome.Conflict(
                    "Bu öğün ${report.conflicts.first()} tarafından zaten mama verildi olarak işaretlenmiş."
                )
            else -> ActionOutcome.Applied("Mama verildi olarak işaretlendi ve aile üyelerine bildirildi.")
        }
    }

    /** Yetkili kullanıcının "mama verildi" işlemini geri alması. */
    suspend fun undoFed(
        familyId: String,
        mealId: String,
        actor: Identity,
        isOwner: Boolean,
    ): ActionOutcome = withContext(io) {
        val mealEntity = mealDao.get(mealId)
            ?: return@withContext ActionOutcome.Error("Öğün bulunamadı.")
        if (mealEntity.status != MealStatus.FED.name) {
            return@withContext ActionOutcome.Applied("Bu öğün zaten \"bekliyor\" durumunda.")
        }
        if (!isOwner && mealEntity.fedByUid != actor.uid) {
            return@withContext ActionOutcome.Error(
                "Geri alma izniniz yok: yalnızca aile sahibi veya işlemi yapan kişi geri alabilir."
            )
        }
        val now = clock.now().toEpochMilli()
        mealDao.updateFedState(
            id = mealId,
            status = MealStatus.PENDING.name,
            fedByUid = null,
            fedByName = null,
            fedAt = null,
            updatedAt = now,
            pendingSync = true,
        )
        syncEngine.submit(OutboxType.UNDO_FED, familyId, mealId, actor.uid, actor.displayName)
        val report = syncEngine.flush()
        when {
            report.failed is AppException.Network || report.notConfigured ->
                ActionOutcome.PendingSync(
                    "Geri alma işareti kaydedildi (senkronize edilmedi). İnternet gelince tamamlanacak."
                )
            report.failed != null -> ActionOutcome.Error(report.failed.toUserMessage())
            else -> ActionOutcome.Applied("Öğün \"bekliyor\" durumuna geri alındı.")
        }
    }

    /** "Gördüm / OK" onayı (mama durumunu değiştirmez). */
    suspend fun acknowledge(
        familyId: String,
        mealId: String,
        actor: Identity,
    ): ActionOutcome = withContext(io) {
        // Aynı üye bu öğünü zaten onayladıysa yeniden kaydetme ve karşı tarafa
        // tekrar bildirim gönderme (bildirim tekrarını önler).
        if (ackDao.get(mealId, actor.uid) != null) {
            return@withContext ActionOutcome.Applied("Bu öğünü zaten gördüğünüzü bildirdiniz.")
        }
        val now = clock.now().toEpochMilli()
        ackDao.upsert(
            com.aile.kedimama.data.local.AckEntity(
                mealId = mealId,
                uid = actor.uid,
                byName = actor.displayName,
                at = now,
            )
        )
        // Not: ACK işleminin opId'si deterministiktir (öğün + üye); böylece sunucu
        // bildirimi yalnızca bir kez üretilir (worker opId ile idempotent çalışır).
        syncEngine.submit(
            type = OutboxType.ACK,
            familyId = familyId,
            mealId = mealId,
            actorUid = actor.uid,
            actorName = actor.displayName,
            opId = "ack_${mealId}_${actor.uid}",
        )
        val report = syncEngine.flush()
        when {
            report.failed is AppException.Network || report.notConfigured ->
                ActionOutcome.PendingSync("Onayınız kaydedildi (şimdilik yalnızca bu cihazda).")
            report.failed != null -> ActionOutcome.Error(report.failed.toUserMessage())
            else -> ActionOutcome.Applied("Bilgiyi gördüğünüz kaydedildi.")
        }
    }

    /** Bir öğünün kimler tarafından onaylandığını üye listesiyle birlikte verir. */
    fun observeAckStatus(familyId: String, mealId: String): Flow<List<AckStatusRow>> =
        combine(
            ackDao.observeForMeal(mealId),
            memberDao.observeForFamily(familyId),
            mealDao.observe(mealId),
        ) { acks, members, mealEntity ->
            val ackMap = acks.associateBy { it.uid }
            val fedByUid = mealEntity?.fedByUid
            members.map { member ->
                // Mamayı veren üye zaten görmüş sayılır; ayrıca "gördüm" işaretlemesi gerekmez.
                val isFeeder = fedByUid != null && fedByUid == member.uid
                AckStatusRow(
                    uid = member.uid,
                    displayName = member.displayName,
                    acknowledged = ackMap.containsKey(member.uid) || isFeeder,
                    acknowledgedByName = ackMap[member.uid]?.byName,
                    isFeeder = isFeeder,
                )
            }
        }

    /** Henüz sunucuya yazılmamış işlem sayısı (senkronizasyon rozeti). */
    fun pendingSyncCountFlow(): Flow<Int> = outboxDao.observeCount()

    suspend fun hasPendingSync(): Boolean = syncEngine.hasPending()

    /** Geçmiş penceresi (mantıksal gün aralığı) — Room önbelleğinden türetilir. */
    suspend fun historyWindow(
        familyId: String,
        from: LocalDate,
        to: LocalDate,
    ): List<Meal> {
        val zone = clock.zone()
        val fromMillis = DayWindow.windowStart(from, zone).toEpochMilli()
        val toMillis = DayWindow.windowStart(to.plusDays(1), zone).toEpochMilli()
        return mealDao.observeRange(familyId, fromMillis, toMillis)
            .first()
            .map { it.toDomain() }
            .sortedBy { it.plannedAt }
    }
}