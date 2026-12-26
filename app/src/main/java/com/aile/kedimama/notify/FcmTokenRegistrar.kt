package com.aile.kedimama.notify

import com.aile.kedimama.data.prefs.UserPrefs
import com.aile.kedimama.data.remote.FamilyRemote
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.repository.AuthRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * FCM cihaz token'ını aile üyesi belgesine kaydeder.
 * Push Worker (Cloudflare), üyelere bildirim gönderirken bu token dizisini kullanır.
 *
 * - Bulut yapılandırılmamışsa (yerel mod) hiçbir şey yapmaz.
 * - Giriş yapılmamışsa veya aile seçilmemişse sessizce geçer (token
 *   sonraki girişte Application başlangıcında tekrar denenir).
 */
@Singleton
class FcmTokenRegistrar @Inject constructor(
    private val authRepository: AuthRepository,
    private val familyRemote: FamilyRemote,
    private val prefs: UserPrefs,
    private val holder: FirebaseHolder,
) {

    /**
     * Güncel FCM token'ını Firebase'den çekip (varsa) üye belgesine kaydeder.
     * Uygulama açılışında, girişte ve aileye katılma/oluşturma sonrasında çağrılır.
     */
    suspend fun syncNow() {
        if (!holder.isConfigured) return
        val messaging = holder.messaging ?: return
        val token = runCatching { messaging.token.await() }.getOrNull() ?: return
        registerIfPossible(token)
    }

    suspend fun registerIfPossible(token: String) {
        if (!holder.isConfigured) return
        val identity = authRepository.currentIdentity() ?: return
        val familyId = prefs.familyId.first() ?: return
        runCatching { familyRemote.registerFcmToken(familyId, identity.uid, token) }
    }

    suspend fun unregisterIfPossible(token: String) {
        if (!holder.isConfigured) return
        val identity = authRepository.currentIdentity() ?: return
        val familyId = prefs.familyId.first() ?: return
        runCatching { familyRemote.unregisterFcmToken(familyId, identity.uid, token) }
    }
}