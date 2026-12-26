package com.aile.kedimama.data.repository

import com.aile.kedimama.core.AppException
import com.aile.kedimama.core.Clock
import com.aile.kedimama.di.ApplicationScope
import com.aile.kedimama.di.IoDispatcher
import com.aile.kedimama.data.local.FamilyDao
import com.aile.kedimama.data.local.FamilyEntity
import com.aile.kedimama.data.local.MealDao
import com.aile.kedimama.data.local.MemberDao
import com.aile.kedimama.data.local.MemberEntity
import com.aile.kedimama.data.local.OutboxDao
import com.aile.kedimama.data.local.ScheduleDao
import com.aile.kedimama.data.local.toDomain
import com.aile.kedimama.data.model.FamilyState
import com.aile.kedimama.data.model.FeedingSchedule
import com.aile.kedimama.data.model.MemberRole
import com.aile.kedimama.data.model.PetSpecies
import com.aile.kedimama.data.prefs.UserPrefs
import com.aile.kedimama.data.remote.AccountRemote
import com.aile.kedimama.data.remote.CloudSync
import com.aile.kedimama.data.remote.FamilyRemote
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.remote.PushRelay
import com.aile.kedimama.data.remote.ScheduleRemote
import com.aile.kedimama.notify.FcmTokenRegistrar
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Aile grubu yaşam döngüsü: oluştur, davet koduyla katıl, ayrıl; durumu izle.
 * Bulut yoksa aynı mantık **yerel** aileyle çalışır (yalnızca bu cihaz).
 */
@Singleton
class FamilyRepository @Inject constructor(
    private val holder: FirebaseHolder,
    private val familyRemote: FamilyRemote,
    private val accountRemote: AccountRemote,
    private val scheduleRemote: ScheduleRemote,
    private val authRepository: AuthRepository,
    private val cloudSync: CloudSync,
    private val pushRelay: PushRelay,
    private val fcmTokenRegistrar: FcmTokenRegistrar,
    private val familyDao: FamilyDao,
    private val memberDao: MemberDao,
    private val scheduleDao: ScheduleDao,
    private val mealDao: MealDao,
    private val outboxDao: OutboxDao,
    private val prefs: UserPrefs,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationScope private val scope: CoroutineScope,
) {

    val isCloud: Boolean get() = holder.isConfigured

    fun observeState(): Flow<FamilyState> = combine(
        prefs.familyId,
        authRepository.identityFlow,
    ) { fid, identity -> fid to identity }
        .distinctUntilChanged()
        .flatMapLatest { (fid, identity) ->
            if (fid == null || identity == null) {
                flowOf(FamilyState.NoFamily)
            } else {
                combine(
                    familyDao.observe(fid),
                    memberDao.observeForFamily(fid),
                    scheduleDao.observeForFamily(fid),
                ) { familyEntity, memberEntities, scheduleEntities ->
                    val family = familyEntity?.let { it.toDomain() }
                    if (family == null) {
                        FamilyState.NoFamily
                    } else {
                        FamilyState.InFamily(
                            family = family,
                            members = memberEntities.map { it.toDomain() },
                            schedules = scheduleEntities.map { it.toDomain() },
                            currentUid = identity.uid,
                        )
                    }
                }
            }
        }

    suspend fun createFamily(familyName: String, catName: String, species: PetSpecies): String {
        val identity = authRepository.currentIdentity()
            ?: throw AppException.Auth("Önce giriş yapmanız gerekiyor.")
        val inviteCode = generateInviteCode()
        return withContext(io) {
            val familyId = if (isCloud) {
                familyRemote.createFamily(
                    ownerUid = identity.uid,
                    ownerName = identity.displayName,
                    familyName = familyName,
                    catName = catName,
                    species = species.code,
                    inviteCode = inviteCode,
                    timezone = clock.zone().id,
                ).also {
                    prefs.setFamilyId(it)
                    cloudSync.start(scope, it)
                    upsertLocalFamily(it, familyName, catName, species, inviteCode, identity.uid)
                    fcmTokenRegistrar.syncNow()
                }
            } else {
                val localId = "local_${UUID.randomUUID().toString().take(8)}"
                upsertLocalFamily(localId, familyName, catName, species, inviteCode, identity.uid)
                prefs.setFamilyId(localId)
                localId
            }
            familyId
        }
    }

    private suspend fun upsertLocalFamily(
        familyId: String,
        familyName: String,
        catName: String,
        species: PetSpecies,
        inviteCode: String,
        ownerUid: String,
    ) {
        familyDao.upsert(
            FamilyEntity(
                id = familyId,
                name = familyName,
                inviteCode = inviteCode,
                catName = catName,
                catPhotoUrl = null,
                species = species.code,
                timezone = clock.zone().id,
                ownerUid = ownerUid,
                updatedAt = clock.now().toEpochMilli(),
            )
        )
        memberDao.upsertAll(
            listOf(
                MemberEntity(
                    familyId = familyId,
                    uid = ownerUid,
                    displayName = authRepository.currentIdentity()?.displayName ?: "Sahip",
                    role = MemberRole.OWNER.name,
                    joinedAt = clock.now().toEpochMilli(),
                    notificationsEnabled = true,
                )
            )
        )
    }

    /** Davet koduyla katılma. Yalnızca bulut modunda geçerlidir. */
    suspend fun joinByCode(code: String): String {
        if (!isCloud) {
            throw AppException.NotConfigured()
        }
        val identity = authRepository.currentIdentity()
            ?: throw AppException.Auth("Önce giriş yapmanız gerekiyor.")
        val normalized = code.trim().uppercase()
        return withContext(io) {
            val familyId = familyRemote.lookupInviteCode(normalized)
                ?: throw AppException.InvalidInviteCode()
            familyRemote.joinFamily(familyId, identity.uid, identity.displayName)
            prefs.setFamilyId(familyId)
            cacheJoinedFamily(familyId, identity)
            cloudSync.start(scope, familyId)
            authRepository.ensureFamilyPrefSynced(identity.uid)
            fcmTokenRegistrar.syncNow()
            familyId
        }
    }

    /**
     * Katılma sonrası aile belgesini yerelde hemen yazar. Böylece ekran bulut
     * dinleyicisini beklemeden dolar ve uygulama yeniden açıldığında "aile yok"
     * durumuna düşmez (dinleyici hatası olsa bile yerel kayıt kalıcıdır).
     */
    private suspend fun cacheJoinedFamily(familyId: String, identity: Identity) {
        val snapshot = runCatching { familyRemote.getFamily(familyId) }.getOrNull() ?: return
        familyDao.upsert(
            FamilyEntity(
                id = familyId,
                name = snapshot.name,
                inviteCode = snapshot.inviteCode,
                catName = snapshot.catName,
                catPhotoUrl = null,
                species = snapshot.species,
                timezone = snapshot.timezone,
                ownerUid = snapshot.ownerUid,
                updatedAt = clock.now().toEpochMilli(),
            )
        )
        memberDao.upsertAll(
            listOf(
                MemberEntity(
                    familyId = familyId,
                    uid = identity.uid,
                    displayName = identity.displayName,
                    role = MemberRole.MEMBER.name,
                    joinedAt = clock.now().toEpochMilli(),
                    notificationsEnabled = true,
                )
            )
        )
    }

    /** Aileden ayrılma: hem sunucu hem yerel temizlik. */
    suspend fun leaveFamily() {
        val identity = authRepository.currentIdentity() ?: return
        val fid = prefs.familyId.first() ?: return
        withContext(io) {
            if (isCloud) {
                cloudSync.stop()
                runCatching {
                    familyRemote.leaveFamily(fid, identity.uid)
                    cleanupLocalFamily(fid)
                }
                // Güvenlik ağı: users/{uid}.familyId sunucuda da temizlenmiş olsun.
                pushRelay.memberRemoved(fid, identity.uid)
            } else {
                cleanupLocalFamily(fid)
            }
            prefs.setFamilyId(null)
        }
    }

    private suspend fun cleanupLocalFamily(familyId: String) {
        outboxDao.clear(familyId)
        mealDao.clear(familyId)
        scheduleDao.clear(familyId)
        memberDao.clear(familyId)
        familyDao.delete(familyId)
    }

    suspend fun refreshSync() {
        val fid = prefs.familyId.first() ?: return
        if (!isCloud) return
        // Yerel mama saatlerini, bulut dinleyicileri başlamadan ÖNCE kopyala:
        // sunucu boşsa (ör. ilk yazım ağ hatasıyla kaybolduysa) dinleyicinin
        // yerel kayıtları silme riskine karşı güvence.
        val localSchedules = scheduleDao.getForFamily(fid).map { it.toDomain() }
        cloudSync.start(scope, fid)
        if (localSchedules.isNotEmpty()) {
            runCatching { bootstrapSchedules(fid, localSchedules) }
        }
    }

    /**
     * Sunucuda hiç mama saati yoksa yerel kayıtları buluta yükler. Böylece
     * çevrimdışı/ilk açılışta oluşturulup yazılamamış saatler kalıcı olarak
     * kaybolmaz; uygulama her açılışta bulutu yerelle tamamlar.
     */
    private suspend fun bootstrapSchedules(fid: String, localSchedules: List<FeedingSchedule>) {
        val remote = scheduleRemote.fetchAll(fid)
        if (remote.isEmpty()) {
            scheduleRemote.replaceAll(fid, localSchedules)
        }
    }

    /**
     * Bir üyenin **hesabını** kalıcı olarak siler (yalnızca aile sahibi).
     *
     * Yetki ve silme işlemi sunucuda (callable Cloud Function `deleteMemberAccount`)
     * yapılır: aile üyeliği, `users/{uid}` profili ve Firebase Authentication hesabı
     * birlikte kaldırılır. İstemci yalnızca çağrıyı tetikler ve yerel önbelleği
     * temizler; arayüzde düğmeyi gizlemek güvenlik için yeterli değildir.
     */
    suspend fun deleteMemberAccount(uid: String) {
        val fid = prefs.familyId.first() ?: return
        if (!isCloud) throw AppException.NotConfigured()
        withContext(io) {
            accountRemote.deleteMemberAccount(fid, uid)
            memberDao.delete(fid, uid)
        }
    }

    /** Bir üyenin bildirim tercihini günceller (sunucu + yerel). */
    suspend fun setMemberNotifications(uid: String, enabled: Boolean) {
        val fid = prefs.familyId.first() ?: return
        withContext(io) {
            if (isCloud) runCatching { familyRemote.setNotificationsEnabled(fid, uid, enabled) }
            val current = memberDao.get(fid, uid) ?: return@withContext
            memberDao.upsertAll(listOf(current.copy(notificationsEnabled = enabled)))
        }
    }

    /**
     * Üyenin kendi görünen adını değiştirir (sunucu + yerel + kimlik profili).
     * Böylece madde kartlarında, üye listesinde ve bildirimlerde yeni ad görünür.
     */
    suspend fun updateMyDisplayName(newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val identity = authRepository.currentIdentity() ?: return
        val fid = prefs.familyId.first() ?: return
        withContext(io) {
            if (isCloud) {
                familyRemote.setMemberDisplayName(fid, identity.uid, trimmed)
            }
            memberDao.get(fid, identity.uid)?.let { current ->
                memberDao.upsertAll(listOf(current.copy(displayName = trimmed)))
            }
            authRepository.updateDisplayName(trimmed)
        }
    }

    suspend fun updateFamilyInfo(familyName: String, catName: String, species: PetSpecies) {
        val identity = authRepository.currentIdentity() ?: return
        val fid = prefs.familyId.first() ?: return
        withContext(io) {
            if (isCloud) {
                runCatching { familyRemote.updateFamily(fid, familyName, catName, null, species.code) }
            }
            familyDao.upsert(
                FamilyEntity(
                    id = fid,
                    name = familyName,
                    inviteCode = familyDao.get(fid)?.inviteCode ?: "",
                    catName = catName,
                    catPhotoUrl = familyDao.get(fid)?.catPhotoUrl,
                    species = species.code,
                    timezone = familyDao.get(fid)?.timezone ?: clock.zone().id,
                    ownerUid = familyDao.get(fid)?.ownerUid ?: identity.uid,
                    updatedAt = clock.now().toEpochMilli(),
                )
            )
        }
    }

    fun currentFamilyIdFlow(): Flow<String?> = prefs.familyId

    suspend fun currentFamilyId(): String? = prefs.familyId.first()

    /** Aile tercihini temizler (çıkış işlemi: bir sonraki girişte eski aile önerilmez). */
    suspend fun clearPrefs() {
        prefs.setFamilyId(null)
    }

    companion object {
        fun generateInviteCode(length: Int = 6): String {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            return buildString { repeat(length) { append(chars[Random.nextInt(chars.length)]) } }
        }
    }
}