package com.aile.kedimama.data.repository

import com.aile.kedimama.core.AppException
import com.aile.kedimama.data.prefs.UserPrefs
import com.aile.kedimama.data.remote.AuthRemote
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Kimlik: kullanıcı UID'si ve görünen adı. Bulut aktifse Firebase UID'si, değilse yerel UID. */
data class Identity(
    val uid: String,
    val displayName: String,
    val isCloud: Boolean,
)

/**
 * Kimlik katmanı. E-posta/şifre, "isimle hızlı giriş" (anonim Firebase hesabı) ve
 * yapılandırma yokken **yerel mod** desteği sunar.
 */
@Singleton
class AuthRepository @Inject constructor(
    private val authRemote: AuthRemote,
    private val holder: FirebaseHolder,
    private val prefs: UserPrefs,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    val isCloud: Boolean get() = holder.isConfigured && authRemote.isAvailable

    private val cachedDisplayName = MutableStateFlow<String?>(null)

    /** Anlık kimlik (varsa). */
    suspend fun currentIdentity(): Identity? {
        val uid = if (isCloud) authRemote.uid else prefs.localUid.first()
        if (uid == null) return null
        val name = when {
            isCloud -> authRemote.displayName ?: cachedDisplayName.value ?: "Kullanıcı"
            else -> prefs.displayName.first() ?: cachedDisplayName.value ?: "Kullanıcı"
        }
        return Identity(uid, name, isCloud)
    }

    /** Kimlik akışı: giriş/çıkış ve aile yönlendirmesi Gate ekranında dinlenir. */
    val identityFlow: Flow<Identity?> = combine(
        uidFlow(),
        prefs.displayName,
        cachedDisplayName,
    ) { uid, storedName, cached ->
        if (uid == null) null
        else Identity(
            uid = uid,
            displayName = cached ?: (if (isCloud) authRemote.displayName else storedName) ?: "Kullanıcı",
            isCloud = isCloud,
        )
    }.distinctUntilChanged()

    private fun uidFlow(): Flow<String?> =
        if (isCloud) authRemote.authStateFlow()
        else prefs.localUid

    /** "İsimle" giriş: bulut açıksa anonim Firebase hesabı, değilse yerel kimlik. */
    suspend fun loginWithName(name: String): Identity {
        val trimmed = name.trim().ifEmpty { "Kullanıcı" }
        return withContext(io) {
            val uid = if (isCloud) {
                authRemote.signInAnonymouslyWithName(trimmed).also { saved ->
                    runCatching { syncServerFamilyId(saved) }
                }
            } else {
                prefs.localUid.first() ?: UUID.randomUUID().toString().also { prefs.setLocalUid(it) }
            }
            prefs.setDisplayName(trimmed)
            cachedDisplayName.value = trimmed
            Identity(uid, trimmed, isCloud)
        }
    }

    suspend fun registerWithEmail(email: String, password: String, name: String): Identity {
        val trimmed = name.trim().ifEmpty { "Kullanıcı" }
        return withContext(io) {
            val uid = authRemote.registerWithEmail(email, password, trimmed)
            runCatching { syncServerFamilyId(uid) }
            prefs.setDisplayName(trimmed)
            cachedDisplayName.value = trimmed
            Identity(uid, trimmed, true)
        }
    }

    suspend fun signInWithEmail(email: String, password: String): Identity {
        return withContext(io) {
            val uid = authRemote.signInWithEmail(email, password)
            val storedName = authRemote.readUserName(uid) ?: "Kullanıcı"
            runCatching { syncServerFamilyId(uid) }
            prefs.setDisplayName(storedName)
            cachedDisplayName.value = storedName
            Identity(uid, storedName, true)
        }
    }

    /**
     * Sunucudaki kullanıcı kaydında aile varsa yerel tercihe işler (uygulama
     * yeniden açıldığında önceki gruba dönülür).
     */
    private suspend fun syncServerFamilyId(uid: String) {
        val serverFamilyId = authRemote.readUserFamilyId(uid)
        if (!serverFamilyId.isNullOrBlank()) {
            prefs.setFamilyId(serverFamilyId)
        }
    }

    suspend fun ensureFamilyPrefSynced(uid: String) {
        if (!isCloud) return
        runCatching { syncServerFamilyId(uid) }
    }

    /**
     * Görünen adı günceller: bulutta Firebase Auth profili + users/{uid},
     * her modda yerel tercih ve anlık önbellek. Kimlik akışı anında güncellenir.
     */
    suspend fun updateDisplayName(name: String) {
        val trimmed = name.trim().ifEmpty { "Kullanıcı" }
        withContext(io) {
            if (isCloud) authRemote.updateDisplayName(trimmed)
            prefs.setDisplayName(trimmed)
            cachedDisplayName.value = trimmed
        }
    }

    fun signOut() {
        authRemote.signOut()
    }

    suspend fun ensureNameAvailable(): String =
        if (isCloud) authRemote.uid?.let { authRemote.displayName ?: "Kullanıcı" } ?: "Kullanıcı"
        else prefs.displayName.first() ?: "Kullanıcı"

    @Suppress("unused")
    private fun notConfiguredException() = AppException.NotConfigured()
}