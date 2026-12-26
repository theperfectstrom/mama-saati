package com.aile.kedimama.data.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Aile grubu. Her ailenin verisi diğerlerinden tamamen ayrıdır (Firestore alt koleksiyonları). */
data class Family(
    val id: String,
    val name: String,
    val inviteCode: String,
    val catName: String,
    val catPhotoUrl: String?,
    /** Evcil hayvan türü (kedi, köpek, …). Boş/bilinmeyen → [PetSpecies.DEFAULT]. */
    val species: PetSpecies = PetSpecies.DEFAULT,
    val timezone: String,
    val ownerUid: String,
    val updatedAt: Instant,
)

/** Aile üyesi. */
data class Member(
    val uid: String,
    val displayName: String,
    val role: MemberRole,
    val joinedAt: Instant,
    val notificationsEnabled: Boolean,
) {
    val isOwner: Boolean get() = role == MemberRole.OWNER
}

/** Günlük tekrar eden mama saati. */
data class FeedingSchedule(
    val id: String,
    val hour: Int,
    val minute: Int,
    val label: String,
    val enabled: Boolean,
    val sortOrder: Int,
) {
    fun labelOrDefault(index: Int): String = label.ifBlank { "Öğün ${index + 1}" }
}

/** Belirli bir gün için somut mama öğünü. */
data class Meal(
    val id: String,
    val familyId: String,
    val date: LocalDate,
    val scheduleId: String,
    val plannedAt: Instant,
    val status: MealStatus,
    val fedByUid: String?,
    val fedByName: String?,
    val fedAt: Instant?,
    /** Yerel olarak işaretlendi ama sunucuya henüz yazılmadı. */
    val pendingSync: Boolean = false,
    /** Existing Room revision; used only to invalidate a reservation after a meal changes. */
    val updatedAt: Instant? = null,
) {
    /**
     * Kullanıcıya gösterilecek **etkin** durum.
     * [MealStatus.PENDING] olan bir öğün, planlanan saatten [graceMinutes] dakika sonra
     * otomatik olarak [MealStatus.LATE] kabul edilir (gecikti).
     */
    fun effectiveStatus(now: Instant, graceMinutes: Long = DEFAULT_GRACE_MINUTES): MealStatus = when {
        status == MealStatus.FED -> MealStatus.FED
        now.isAfter(plannedAt.plusSeconds(graceMinutes * 60)) -> MealStatus.LATE
        else -> MealStatus.PENDING
    }

    /** Gecikme süresi (dakika). Fed değilse ve planlanan saat geçtiyse pozitiftir. */
    fun lateMinutes(now: Instant, zone: ZoneId): Long {
        if (status == MealStatus.FED) {
            val fed = fedAt ?: return 0
            val diff = fed.epochSecond - plannedAt.epochSecond
            return if (diff > 0) diff / 60 else 0
        }
        val diff = now.epochSecond - plannedAt.epochSecond
        return if (diff > 0) diff / 60 else 0
    }

    companion object {
        const val DEFAULT_GRACE_MINUTES = 15L

        /** Deterministik öğün kimliği: aynı gün + saat → aynı doküman (idempotent). */
        fun idFor(date: LocalDate, scheduleId: String): String = "${date}_$scheduleId"
    }
}

/** Bir öğün için "gördüm / OK" onayı. Mama durumunu değiştirmez. */
data class Ack(
    val mealId: String,
    val uid: String,
    val byName: String,
    val at: Instant,
)

/** Öğün + onaylar birleşik görünümü (UI için). */
data class MealWithAcks(
    val meal: Meal,
    val acks: List<Ack> = emptyList(),
)

/** Öğün için bir üyenin onay (OK) durumu. */
data class AckStatusRow(
    val uid: String,
    val displayName: String,
    val acknowledged: Boolean,
    val acknowledgedByName: String?,
    /** Mamayı bu üye verdi; "gördüm" işaretlemesi gerekmez, otomatik görmüş sayılır. */
    val isFeeder: Boolean = false,
)

/** Aile ekranı için toplu durum. */
sealed interface FamilyState {
    /** Bulut yapılandırılmamış; yalnızca yerel mod. */
    data class NotConfigured(val local: LocalFamilyState) : FamilyState

    /** Giriş yapılmış ama aile yok. */
    data object NoFamily : FamilyState

    /** Aileye üye. */
    data class InFamily(
        val family: Family,
        val members: List<Member>,
        val schedules: List<FeedingSchedule>,
        val currentUid: String,
    ) : FamilyState {
        val currentMember: Member? get() = members.firstOrNull { it.uid == currentUid }
        val isOwner: Boolean get() = family.ownerUid == currentUid
    }
}

/** Yalnızca-yerel modda aile durumu. */
data class LocalFamilyState(
    val hasFamily: Boolean,
    val familyName: String = "",
    val catName: String = "",
    val species: PetSpecies = PetSpecies.DEFAULT,
)
