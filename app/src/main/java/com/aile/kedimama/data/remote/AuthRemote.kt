package com.aile.kedimama.data.remote

import com.aile.kedimama.core.AppException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Firebase Authentication sarmalayıcısı.
 *
 * `google-services.json` gerçek projeyle değiştirilmediyse hiçbir metot çağrılmaz;
 * [AuthRepository] yerel moda düşer.
 */
@Singleton
class AuthRemote @Inject constructor(
    private val holder: FirebaseHolder,
) {

    val isAvailable: Boolean get() = holder.isConfigured && holder.auth != null

    val uid: String? get() = holder.auth?.currentUser?.uid

    val displayName: String? get() = holder.auth?.currentUser?.displayName

    fun authStateFlow(): Flow<String?> = callbackFlow {
        val auth = holder.auth
        if (auth == null) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    /** İsimle hızlı giriş: anonim hesap oluşturur, görünen adı sunucuda saklar. */
    suspend fun signInAnonymouslyWithName(name: String): String {
        val auth = requireAuth()
        val result = try {
            auth.signInAnonymously().await()
        } catch (e: Exception) {
            throw e.toAppException()
        }
        val user = result.user ?: throw AppException.Auth("Giriş yapılamadı. Lütfen tekrar deneyin.")
        runCatching { user.updateProfile(displayNameRequest(name)).await() }
        saveUserProfile(user.uid, name)
        return user.uid
    }

    suspend fun registerWithEmail(email: String, password: String, name: String): String {
        val auth = requireAuth()
        val result = try {
            auth.createUserWithEmailAndPassword(email.trim(), password).await()
        } catch (e: Exception) {
            throw e.toAppException()
        }
        val user = result.user ?: throw AppException.Auth("Hesap oluşturulamadı.")
        runCatching { user.updateProfile(displayNameRequest(name)).await() }
        saveUserProfile(user.uid, name)
        return user.uid
    }

    suspend fun signInWithEmail(email: String, password: String): String {
        val auth = requireAuth()
        val result = try {
            auth.signInWithEmailAndPassword(email.trim(), password).await()
        } catch (e: Exception) {
            throw e.toAppException()
        }
        val user = result.user ?: throw AppException.Auth("Giriş yapılamadı.")
        if (user.displayName.isNullOrBlank()) {
            val stored = readUserName(user.uid)
            if (!stored.isNullOrBlank()) {
                runCatching {
                    user.updateProfile(displayNameRequest(stored)).await()
                }
            }
        }
        return user.uid
    }

    /** Görünen adı günceller: Firebase Auth profili ve users/{uid} belgesi. */
    suspend fun updateDisplayName(name: String) {
        val user = holder.auth?.currentUser ?: return
        runCatching { user.updateProfile(displayNameRequest(name)).await() }
        saveUserProfile(user.uid, name)
    }

    fun signOut() {
        holder.auth?.signOut()
    }

    suspend fun saveUserProfile(uid: String, name: String) {
        val store = holder.firestore ?: return
        runCatching {
            store.document(Paths.user(uid)).set(
                mapOf(
                    "displayName" to name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
                SetOptions.merge(),
            ).await()
        }
    }

    suspend fun readUserName(uid: String): String? {
        val store = holder.firestore ?: return null
        return runCatching {
            store.document(Paths.user(uid)).get().await().getString("displayName")
        }.getOrNull()
    }

    suspend fun readUserFamilyId(uid: String): String? {
        val store = holder.firestore ?: return null
        return runCatching {
            store.document(Paths.user(uid)).get().await().getString("familyId")
        }.getOrNull()
    }

    suspend fun writeUserFamilyId(uid: String, familyId: String?) {
        val store = holder.firestore ?: return
        runCatching {
            store.document(Paths.user(uid)).set(
                mapOf(
                    "familyId" to familyId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
                SetOptions.merge(),
            ).await()
        }
    }

    private fun requireAuth(): FirebaseAuth =
        holder.auth ?: throw AppException.NotConfigured()

    private fun Exception.toAppException(): AppException = when (this) {
        is AppException -> this
        is FirebaseAuthUserCollisionException ->
            AppException.Auth("Bu e-posta ile kayıtlı bir hesap zaten var. Giriş yapmayı deneyin.")
        is FirebaseAuthWeakPasswordException ->
            AppException.Auth("Şifre çok zayıf. En az 6 karakter kullanın.")
        is FirebaseAuthException -> when (errorCode) {
            "ERROR_INVALID_EMAIL" -> AppException.Auth("E-posta adresi geçersiz.")
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" ->
                AppException.Auth("E-posta veya şifre hatalı.")
            "ERROR_USER_NOT_FOUND" -> AppException.Auth("Bu e-posta ile kayıtlı hesap bulunamadı.")
            "ERROR_NETWORK_REQUEST_FAILED" -> AppException.Network(this)
            "ERROR_TOO_MANY_REQUESTS" -> AppException.Auth("Çok fazla deneme yapıldı. Lütfen biraz bekleyin.")
            else -> AppException.Auth("Kimlik doğrulama hatası: ${message ?: errorCode}")
        }
        else -> AppException.Auth("Giriş yapılamadı: ${message ?: "bilinmeyen hata"}")
    }
}

private fun displayNameRequest(name: String): com.google.firebase.auth.UserProfileChangeRequest =
    com.google.firebase.auth.UserProfileChangeRequest.Builder().setDisplayName(name).build()
