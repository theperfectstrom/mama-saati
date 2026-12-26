package com.aile.kedimama.data.remote

import com.aile.kedimama.core.Clock
import com.aile.kedimama.core.DayWindow
import com.aile.kedimama.di.IoDispatcher
import com.aile.kedimama.data.local.AckDao
import com.aile.kedimama.data.local.AckEntity
import com.aile.kedimama.data.local.FamilyDao
import com.aile.kedimama.data.local.FamilyEntity
import com.aile.kedimama.data.local.MealDao
import com.aile.kedimama.data.local.MealEntity
import com.aile.kedimama.data.local.MemberDao
import com.aile.kedimama.data.local.MemberEntity
import com.aile.kedimama.data.local.OutboxDao
import com.aile.kedimama.data.local.ScheduleDao
import com.aile.kedimama.data.local.ScheduleEntity
import com.aile.kedimama.data.model.PetSpecies
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Firestore snapshot listener'larını kurar ve her güncellemeyi Room'a yazar.
 *
 * - Aile belgesi, üyeler ve mama saatleri: tam koleksiyon.
 * - Öğünler: yalnızca canlı pencere (dün..+2 gün). Geçmiş ayrı sorgulanır.
 * - `pendingSync = true` olan (henüz sunucuya yazılmamış) yerel öğünler, sunucu
 *   tarafından ezilmez; outbox kuyruğu bunları sonradan uzlaştırır.
 * - Onaylar (`acks`) öğün belgesi içindeki haritadan okunur; kendi OK işlemi
 *   outbox'ta bekliyorsa ezilmez.
 */
@Singleton
class CloudSync @Inject constructor(
    private val holder: FirebaseHolder,
    private val familyDao: FamilyDao,
    private val memberDao: MemberDao,
    private val scheduleDao: ScheduleDao,
    private val mealDao: MealDao,
    private val ackDao: AckDao,
    private val outboxDao: OutboxDao,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    private var scope: CoroutineScope? = null
    private var familyId: String? = null
    private val registrations = mutableListOf<ListenerRegistration>()

    fun start(scope: CoroutineScope, familyId: String) {
        if (this.familyId == familyId && registrations.isNotEmpty()) return
        stop()
        this.scope = scope
        this.familyId = familyId
        val db = holder.firestore ?: return
        val fid = familyId
        val today = DayWindow.logicalDate(clock.now(), clock.zone())

        registrations += db.document(Paths.family(fid)).addSnapshotListener { snap, error ->
            if (error != null) return@addSnapshotListener
            val scope = scope ?: return@addSnapshotListener
            if (snap != null && snap.exists()) {
                scope.launch(io) { familyDao.upsert(snap.toFamilyEntity()) }
            } else {
                scope.launch(io) {
                    familyDao.delete(fid)
                    mealDao.clear(fid)
                    memberDao.clear(fid)
                    scheduleDao.clear(fid)
                }
            }
        }

        registrations += db.collection(Paths.members(fid)).addSnapshotListener { snap, error ->
            if (error != null || snap == null) return@addSnapshotListener
            val scope = scope ?: return@addSnapshotListener
            scope.launch(io) {
                val entities = snap.documents.mapNotNull { it.toMemberEntity(fid) }
                memberDao.upsertAll(entities)
                // Sunucu listesi boşsa yerel kayıtları SİLME: henüz buluta
                // yazılmamış (çevrimdışı/başarısız yazım) veriyi kaybetmemek için.
                if (entities.isNotEmpty()) memberDao.deleteMissing(fid, entities.map { it.uid })
            }
        }

        registrations += db.collection(Paths.schedules(fid)).addSnapshotListener { snap, error ->
            if (error != null || snap == null) return@addSnapshotListener
            val scope = scope ?: return@addSnapshotListener
            scope.launch(io) {
                val entities = snap.documents.mapNotNull { it.toScheduleEntity(fid) }
                scheduleDao.upsertAll(entities)
                // Sunucu listesi boşsa yerel mama saatlerini SİLME: aksi halde
                // buluta yazılamamış (çevrimdışı oluşturulmuş) kayıtlar kaybolur.
                if (entities.isNotEmpty()) scheduleDao.deleteMissing(fid, entities.map { it.id })
                // Yerel (uzlaştırılmış) saat listesine göre, artık var olmayan
                // saatlerin TÜM (geçmiş dahil) öğünlerini temizle. Anlık görüntünün
                // önbellekten gelmesi engel değildir; liste boşsa temizlik yapılmaz.
                val keepIds = scheduleDao.getForFamily(fid).map { it.id }
                if (keepIds.isNotEmpty()) {
                    val orphanIds = mealDao.orphanMealIds(fid, 0L, keepIds)
                    mealDao.deleteOrphanMeals(fid, 0L, keepIds)
                    ackDao.deleteOrphanAcks()
                    // Sunucudaki yetim öğünleri de temizle (eski sürümlerden kalanlar).
                    orphanIds.forEach { id ->
                        runCatching { db.document(Paths.meal(fid, id)).delete().await() }
                    }
                }
            }
        }

        attachMealsListener(today)
    }

    /** Canlı öğün penceresini dinler. */
    private fun attachMealsListener(today: LocalDate) {
        val fid = familyId ?: return
        val db = holder.firestore ?: return
        val dates = (0..3).map { today.minusDays(1).plusDays(it.toLong()).toString() }

        registrations += db.collection(Paths.meals(fid))
            .whereIn("date", dates)
            .addSnapshotListener { snap, error ->
                if (error != null || snap == null) return@addSnapshotListener
                val scope = scope ?: return@addSnapshotListener
                scope.launch(io) {
                    // Silinmiş mama saatlerine ait (ör. Firestore yerel önbelleğinde
                    // kalmış) öğünlerin yeniden eklenmesini engelle. Yerel saat listesi
                    // boşsa (ilk kurulum) filtre uygulanmaz.
                    val knownScheduleIds = scheduleDao.getForFamily(fid).map { it.id }.toSet()
                    for (doc in snap.documents) {
                        val entity = doc.toMealEntity(fid) ?: continue
                        if (knownScheduleIds.isNotEmpty() && entity.scheduleId !in knownScheduleIds) continue
                        val local = mealDao.get(entity.id)
                        if (local?.pendingSync == true) continue // outbox uzlaştıracak
                        mealDao.upsert(entity)
                        // Onaylar: yerel ACK outbox'ta beklemiyorsa sunucudan yaz
                        if (outboxDao.find(entity.id, "ACK") == null) {
                            ackDao.clearForMeal(entity.id)
                            doc.toAckEntities(entity.id, clock.now().toEpochMilli())
                                .forEach { ackDao.upsert(it) }
                        }
                    }
                }
            }
    }

    fun restartForNewDay() {
        val fid = familyId ?: return
        stop()
        val newScope = scope ?: return
        start(newScope, fid)
    }

    fun stop() {
        familyId = null
        scope = null
        registrations.forEach { it.remove() }
        registrations.clear()
    }

    // ---- Mapper'lar (Firestore belgesi -> varlık) ----

    private fun DocumentSnapshot.toFamilyEntity(): FamilyEntity = FamilyEntity(
        id = id,
        name = getString("name").orEmpty(),
        inviteCode = getString("inviteCode").orEmpty(),
        catName = getString("catName").orEmpty(),
        catPhotoUrl = getString("catPhotoUrl"),
        species = getString("species")?.takeIf { it.isNotBlank() } ?: PetSpecies.DEFAULT.code,
        timezone = getString("timezone") ?: clock.zone().id,
        ownerUid = getString("ownerUid").orEmpty(),
        updatedAt = (getTimestamp("updatedAt") ?: Timestamp.now()).toDate().time,
    )

    private fun DocumentSnapshot.toMemberEntity(fid: String): MemberEntity? {
        val uid = id
        return MemberEntity(
            familyId = fid,
            uid = uid,
            displayName = getString("displayName") ?: "Üye",
            role = getString("role") ?: "MEMBER",
            joinedAt = (getTimestamp("joinedAt") ?: Timestamp.now()).toDate().time,
            notificationsEnabled = getBoolean("notificationsEnabled") ?: true,
        )
    }

    private fun DocumentSnapshot.toScheduleEntity(fid: String): ScheduleEntity? {
        val hour = getLong("hour") ?: return null
        return ScheduleEntity(
            id = id,
            familyId = fid,
            hour = hour.toInt(),
            minute = (getLong("minute") ?: 0L).toInt(),
            label = getString("label").orEmpty(),
            enabled = getBoolean("enabled") ?: true,
            sortOrder = (getLong("sortOrder") ?: 0L).toInt(),
        )
    }
}