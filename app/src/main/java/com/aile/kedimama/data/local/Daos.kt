package com.aile.kedimama.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FamilyDao {
    @Query("SELECT * FROM families WHERE id = :id LIMIT 1")
    fun observe(id: String): Flow<FamilyEntity?>

    @Query("SELECT * FROM families LIMIT 1")
    fun observeAny(): Flow<FamilyEntity?>

    @Query("SELECT * FROM families WHERE id = :id LIMIT 1")
    suspend fun get(id: String): FamilyEntity?

    @Upsert
    suspend fun upsert(entity: FamilyEntity)

    @Query("DELETE FROM families")
    suspend fun clear()

    @Query("DELETE FROM families WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface MemberDao {
    @Query("SELECT * FROM members WHERE familyId = :familyId ORDER BY joinedAt ASC")
    fun observeForFamily(familyId: String): Flow<List<MemberEntity>>

    @Upsert
    suspend fun upsertAll(entities: List<MemberEntity>)

    @Query("DELETE FROM members WHERE familyId = :familyId AND uid NOT IN (:keepUids)")
    suspend fun deleteMissing(familyId: String, keepUids: List<String>)

    @Query("DELETE FROM members WHERE familyId = :familyId AND uid = :uid")
    suspend fun delete(familyId: String, uid: String)

    @Query("DELETE FROM members WHERE familyId = :familyId")
    suspend fun clear(familyId: String)

    @Query("SELECT * FROM members WHERE familyId = :familyId AND uid = :uid LIMIT 1")
    suspend fun get(familyId: String, uid: String): MemberEntity?
}

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM schedules WHERE familyId = :familyId ORDER BY sortOrder ASC, hour ASC, minute ASC")
    fun observeForFamily(familyId: String): Flow<List<ScheduleEntity>>

    @Query("SELECT * FROM schedules ORDER BY hour ASC, minute ASC")
    suspend fun all(): List<ScheduleEntity>

    @Query("SELECT * FROM schedules WHERE familyId = :familyId ORDER BY sortOrder ASC, hour ASC, minute ASC")
    suspend fun getForFamily(familyId: String): List<ScheduleEntity>

    @Upsert
    suspend fun upsertAll(entities: List<ScheduleEntity>)

    @Query("DELETE FROM schedules WHERE familyId = :familyId AND id NOT IN (:keepIds)")
    suspend fun deleteMissing(familyId: String, keepIds: List<String>)

    @Query("DELETE FROM schedules WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM schedules WHERE familyId = :familyId")
    suspend fun clear(familyId: String)
}

@Dao
interface MealDao {
    @Query("SELECT * FROM meals WHERE familyId = :familyId AND date = :date ORDER BY plannedAt ASC")
    fun observeForDate(familyId: String, date: String): Flow<List<MealEntity>>

    @Query("SELECT * FROM meals WHERE familyId = :familyId AND plannedAt >= :from AND plannedAt < :to ORDER BY plannedAt ASC")
    fun observeRange(familyId: String, from: Long, to: Long): Flow<List<MealEntity>>

    @Query("SELECT * FROM meals WHERE id = :id LIMIT 1")
    fun observe(id: String): Flow<MealEntity?>

    @Query("SELECT * FROM meals WHERE id = :id LIMIT 1")
    suspend fun get(id: String): MealEntity?

    @Query("SELECT * FROM meals WHERE familyId = :familyId AND date = :date")
    suspend fun getForDate(familyId: String, date: String): List<MealEntity>

    @Upsert
    suspend fun upsert(entity: MealEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: MealEntity): Long

    @Update
    suspend fun update(entity: MealEntity)

    @Query(
        """
        UPDATE meals SET status = :status, fedByUid = :fedByUid, fedByName = :fedByName,
                         fedAt = :fedAt, updatedAt = :updatedAt, pendingSync = :pendingSync
        WHERE id = :id
        """
    )
    suspend fun updateFedState(
        id: String,
        status: String,
        fedByUid: String?,
        fedByName: String?,
        fedAt: Long?,
        updatedAt: Long,
        pendingSync: Boolean,
    )

    @Query("UPDATE meals SET pendingSync = :pending WHERE id = :id")
    suspend fun setPendingSync(id: String, pending: Boolean)

    /** Bugünün henüz verilmemiş öğününün saatini (saat düzenlemesi) günceller. */
    @Query("UPDATE meals SET plannedAt = :plannedAt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updatePlannedAt(id: String, plannedAt: Long, updatedAt: Long)

    /**
     * Bir mama saatine ait, verilen tarihten itibaren **henüz verilmemiş** öğünler.
     * Mama saati düzenlendiğinde planlanan saatleri yeniden hesaplamak için kullanılır
     * (verilmiş öğünler tarihsel kayıt olarak korunur).
     */
    @Query(
        "SELECT * FROM meals WHERE familyId = :familyId AND scheduleId = :scheduleId " +
            "AND date >= :fromDate AND status != :fedStatus ORDER BY plannedAt ASC"
    )
    suspend fun getUpcomingForSchedule(
        familyId: String,
        scheduleId: String,
        fromDate: String,
        fedStatus: String,
    ): List<MealEntity>

    /** Bir mama saatine ait bugün ve gelecekteki öğünleri siler (geçmiş korunur). */
    @Query("DELETE FROM meals WHERE familyId = :familyId AND scheduleId = :scheduleId AND plannedAt >= :fromMillis")
    suspend fun deleteForScheduleFrom(familyId: String, scheduleId: String, fromMillis: Long)

    /** Artık var olmayan mama saatlerine ait güncel/gelecek öğünleri temizler. */
    @Query("DELETE FROM meals WHERE familyId = :familyId AND plannedAt >= :fromMillis AND scheduleId NOT IN (:keepScheduleIds)")
    suspend fun deleteOrphanMeals(familyId: String, fromMillis: Long, keepScheduleIds: List<String>)

    /** Sunucuda da temizlenecek yetim (silinmiş saate ait) öğün kimlikleri. */
    @Query("SELECT id FROM meals WHERE familyId = :familyId AND plannedAt >= :fromMillis AND scheduleId NOT IN (:keepScheduleIds)")
    suspend fun orphanMealIds(familyId: String, fromMillis: Long, keepScheduleIds: List<String>): List<String>

    @Query("SELECT * FROM meals WHERE pendingSync = 1")
    suspend fun pendingSyncMeals(): List<MealEntity>

    @Query("DELETE FROM meals WHERE familyId = :familyId")
    suspend fun clear(familyId: String)
}

@Dao
interface AckDao {
    @Query("SELECT * FROM acks WHERE mealId = :mealId ORDER BY at ASC")
    fun observeForMeal(mealId: String): Flow<List<AckEntity>>

    @Query("SELECT * FROM acks WHERE mealId = :mealId AND uid = :uid LIMIT 1")
    suspend fun get(mealId: String, uid: String): AckEntity?

    @Query("SELECT * FROM acks WHERE mealId IN (:mealIds)")
    fun observeForMeals(mealIds: List<String>): Flow<List<AckEntity>>

    @Upsert
    suspend fun upsert(entity: AckEntity)

    @Query("DELETE FROM acks WHERE mealId IN (SELECT id FROM meals WHERE familyId = :familyId)")
    suspend fun clearForFamily(familyId: String)

    @Query("DELETE FROM acks WHERE mealId = :mealId")
    suspend fun clearForMeal(mealId: String)

    @Query("DELETE FROM acks WHERE mealId NOT IN (SELECT id FROM meals)")
    suspend fun deleteOrphanAcks()
}

@Dao
interface OutboxDao {
    @Query("SELECT * FROM outbox ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<OutboxEntity>>

    @Query("SELECT * FROM outbox ORDER BY createdAt ASC")
    suspend fun all(): List<OutboxEntity>

    @Query("SELECT COUNT(*) FROM outbox")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM outbox")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: OutboxEntity)

    @Query("DELETE FROM outbox WHERE opId = :opId")
    suspend fun delete(opId: String)

    @Query("DELETE FROM outbox WHERE familyId = :familyId")
    suspend fun clear(familyId: String)

    @Query("UPDATE outbox SET attempts = attempts + 1, lastError = :error WHERE opId = :opId")
    suspend fun markFailed(opId: String, error: String?)

    @Query("SELECT * FROM outbox WHERE mealId = :mealId AND type = :type LIMIT 1")
    suspend fun find(mealId: String, type: String): OutboxEntity?
}
