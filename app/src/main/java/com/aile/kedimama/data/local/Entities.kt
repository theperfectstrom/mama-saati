package com.aile.kedimama.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.aile.kedimama.data.model.PetSpecies

/**
 * Room varlıkları: Firestore'un yerel yansıması + çevrimdışı işlem kuyruğu (outbox).
 * Tüm zaman alanları epoch-millis (Long), tarihler ISO "yyyy-MM-dd" (String) tutulur.
 */

@Entity(tableName = "families")
data class FamilyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val inviteCode: String,
    val catName: String,
    val catPhotoUrl: String?,
    /** Tür kodu (bkz. [PetSpecies.code]). Migration 1→2 ile eklenir; eski kayıtlar "cat". */
    val species: String = PetSpecies.DEFAULT.code,
    val timezone: String,
    val ownerUid: String,
    val updatedAt: Long,
)

@Entity(tableName = "members", primaryKeys = ["familyId", "uid"], indices = [Index("familyId")])
data class MemberEntity(
    val familyId: String,
    val uid: String,
    val displayName: String,
    val role: String,
    val joinedAt: Long,
    val notificationsEnabled: Boolean,
)

@Entity(tableName = "schedules", indices = [Index("familyId")])
data class ScheduleEntity(
    @PrimaryKey val id: String,
    val familyId: String,
    val hour: Int,
    val minute: Int,
    val label: String,
    val enabled: Boolean,
    val sortOrder: Int,
)

@Entity(
    tableName = "meals",
    indices = [Index("familyId", "date"), Index(value = ["id"], unique = true)]
)
data class MealEntity(
    @PrimaryKey val id: String,
    val familyId: String,
    val date: String,
    val scheduleId: String,
    val plannedAt: Long,
    val status: String,
    val fedByUid: String?,
    val fedByName: String?,
    val fedAt: Long?,
    val updatedAt: Long,
    val pendingSync: Boolean,
)

@Entity(tableName = "acks", primaryKeys = ["mealId", "uid"], indices = [Index("mealId")])
data class AckEntity(
    val mealId: String,
    val uid: String,
    val byName: String,
    val at: Long,
)

/**
 * Kalıcı çevrimdışı işlem kuyruğu. Uygulama kapansa/çökse bile kaybolmaz;
 * WorkManager bağlantı gelince sırayla işler.
 */
@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey val opId: String,
    val type: String,
    val familyId: String,
    val mealId: String,
    val actorUid: String,
    val actorName: String,
    val createdAt: Long,
    val attempts: Int = 0,
    val lastError: String? = null,
)
