package com.aile.kedimama.data.remote

import com.aile.kedimama.core.AppException
import com.aile.kedimama.data.model.PetSpecies
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Aile grubu ve üyelik işlemleri (Firestore).
 * Tüm yazmalar güvenlik kurallarıyla korunur; istemci yalnızca kendi üyeliğini
 * ve (sahipse) aile belgesini değiştirebilir.
 */
@Singleton
class FamilyRemote @Inject constructor(
    private val holder: FirebaseHolder,
) {

    private val store get() = holder.firestore

    /**
     * Yeni aile oluşturur ve davet kodunu rezerve eder.
     * @return oluşturulan familyId
     */
    suspend fun createFamily(
        ownerUid: String,
        ownerName: String,
        familyName: String,
        catName: String,
        species: String,
        inviteCode: String,
        timezone: String,
    ): String {
        val db = store ?: throw AppException.NotConfigured()
        val familyRef = db.collection(Paths.FAMILIES).document()
        val now = FieldValue.serverTimestamp()
        try {
            db.runBatch { batch ->
                batch.set(
                    familyRef,
                    mapOf(
                        "name" to familyName,
                        "catName" to catName,
                        "catPhotoUrl" to null,
                        "species" to species,
                        "timezone" to timezone,
                        "ownerUid" to ownerUid,
                        "inviteCode" to inviteCode.uppercase(),
                        "createdAt" to now,
                        "updatedAt" to now,
                    ),
                )
                batch.set(
                    db.document(Paths.inviteCode(inviteCode)),
                    mapOf("familyId" to familyRef.id, "createdAt" to now),
                )
                batch.set(
                    familyRef.collection("members").document(ownerUid),
                    mapOf(
                        "displayName" to ownerName,
                        "role" to "OWNER",
                        "joinedAt" to now,
                        "notificationsEnabled" to true,
                        "fcmTokens" to emptyList<String>(),
                    ),
                )
                batch.set(
                    db.document(Paths.user(ownerUid)),
                    mapOf("familyId" to familyRef.id, "displayName" to ownerName, "updatedAt" to now),
                    SetOptions.merge(),
                )
            }.await()
        } catch (e: Exception) {
            throw e.toDataException()
        }
        return familyRef.id
    }

    /** Davet kodunu aile kimliğine çevirir. Kod yoksa `null`. */
    suspend fun lookupInviteCode(code: String): String? {
        val db = store ?: throw AppException.NotConfigured()
        return try {
            val snap = db.document(Paths.inviteCode(code.trim())).get().await()
            if (!snap.exists()) null else snap.getString("familyId")
        } catch (e: Exception) {
            throw e.toDataException()
        }
    }

    /** Var olan aileye katılır (kendi üyelik belgesini yazar). */
    suspend fun joinFamily(familyId: String, uid: String, displayName: String) {
        val db = store ?: throw AppException.NotConfigured()
        val now = FieldValue.serverTimestamp()
        try {
            db.runBatch { batch ->
                batch.set(
                    db.document(Paths.member(familyId, uid)),
                    mapOf(
                        "displayName" to displayName,
                        "role" to "MEMBER",
                        "joinedAt" to now,
                        "notificationsEnabled" to true,
                        "fcmTokens" to emptyList<String>(),
                    ),
                    SetOptions.merge(),
                )
                batch.set(
                    db.document(Paths.user(uid)),
                    mapOf("familyId" to familyId, "displayName" to displayName, "updatedAt" to now),
                    SetOptions.merge(),
                )
            }.await()
        } catch (e: Exception) {
            throw e.toDataException()
        }
    }

    suspend fun leaveFamily(familyId: String, uid: String) {
        val db = store ?: return
        runCatching {
            db.runBatch { batch ->
                batch.delete(db.document(Paths.member(familyId, uid)))
                batch.set(
                    db.document(Paths.user(uid)),
                    mapOf("familyId" to null, "updatedAt" to FieldValue.serverTimestamp()),
                    SetOptions.merge(),
                )
            }.await()
        }
    }

    suspend fun updateFamily(
        familyId: String,
        familyName: String,
        catName: String,
        catPhotoUrl: String?,
        species: String,
    ) {
        val db = store ?: throw AppException.NotConfigured()
        try {
            db.document(Paths.family(familyId)).set(
                mapOf(
                    "name" to familyName,
                    "catName" to catName,
                    "catPhotoUrl" to catPhotoUrl,
                    "species" to species,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
                SetOptions.merge(),
            ).await()
        } catch (e: Exception) {
            throw e.toDataException()
        }
    }

    /** Üyenin kendi görünen adını günceller (yalnızca kendi üyelik belgesi). */
    suspend fun setMemberDisplayName(familyId: String, uid: String, displayName: String) {
        val db = store ?: throw AppException.NotConfigured()
        try {
            db.document(Paths.member(familyId, uid))
                .set(mapOf("displayName" to displayName), SetOptions.merge())
                .await()
        } catch (e: Exception) {
            throw e.toDataException()
        }
    }

    suspend fun setNotificationsEnabled(familyId: String, uid: String, enabled: Boolean) {
        val db = store ?: return
        runCatching {
            db.document(Paths.member(familyId, uid))
                .set(mapOf("notificationsEnabled" to enabled), SetOptions.merge())
                .await()
        }
    }

    suspend fun registerFcmToken(familyId: String, uid: String, token: String) {
        val db = store ?: return
        runCatching {
            db.document(Paths.member(familyId, uid))
                .set(mapOf("fcmTokens" to FieldValue.arrayUnion(token)), SetOptions.merge())
                .await()
        }
    }

    suspend fun unregisterFcmToken(familyId: String, uid: String, token: String) {
        val db = store ?: return
        runCatching {
            db.document(Paths.member(familyId, uid))
                .set(mapOf("fcmTokens" to FieldValue.arrayRemove(token)), SetOptions.merge())
                .await()
        }
    }

    /** Aile belgesinin anlık görüntüsü (yeni katılan cihazın yerelde anında göstermesi için). */
    data class FamilySnapshot(
        val name: String,
        val catName: String,
        val inviteCode: String,
        val ownerUid: String,
        val timezone: String,
        val species: String,
    )

    /** Aile belgesini okur. Yoksa `null`. */
    suspend fun getFamily(familyId: String): FamilySnapshot? {
        val db = store ?: return null
        return runCatching {
            val snap = db.document(Paths.family(familyId)).get().await()
            if (!snap.exists()) {
                null
            } else {
                FamilySnapshot(
                    name = snap.getString("name").orEmpty(),
                    catName = snap.getString("catName").orEmpty(),
                    inviteCode = snap.getString("inviteCode").orEmpty(),
                    ownerUid = snap.getString("ownerUid").orEmpty(),
                    timezone = snap.getString("timezone") ?: java.time.ZoneId.systemDefault().id,
                    species = snap.getString("species")?.takeIf { it.isNotBlank() }
                        ?: PetSpecies.DEFAULT.code,
                )
            }
        }.getOrNull()
    }

    private fun Exception.toDataException(): AppException = when (this) {
        is AppException -> this
        is com.google.firebase.firestore.FirebaseFirestoreException -> when (code) {
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                AppException.Permission()
            com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE ->
                AppException.Network(this)
            com.google.firebase.firestore.FirebaseFirestoreException.Code.NOT_FOUND ->
                AppException.NotFound()
            else -> AppException.Unknown(message, this)
        }
        else -> AppException.Unknown(message, this)
    }
}
