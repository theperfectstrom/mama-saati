package com.aile.kedimama.data.remote

import com.aile.kedimama.di.ApplicationScope
import com.aile.kedimama.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sunucu tarafı olayları ücretsiz push Worker'ına (Cloudflare) **en iyi çaba** ile bildirir.
 *
 * - Firestore yazımı zaten başarılı olduktan sonra çağrılır; bu adım asla
 *   ana işlemi bloklamaz veya başarısız kılmaz.
 * - Çağıranın Firebase ID token'ı `Authorization: Bearer` ile gönderilir;
 *   Worker yetkiyi (üyelik/sahiplik) sunucu tarafında doğrular (APK içinde sır yok).
 *
 * Olaylar:
 *  - [relay]: mama verildi / geri alındı → diğer üyelere FCM bildirimi.
 *  - [testNotification]: sahip → tüm aile üyelerine deneme bildirimi (sahip dahil).
 *  - [memberRemoved]: üye çıkarıldı → çıkarılan kullanıcının `users/{uid}.familyId`
 *    alanı servis hesabıyla temizlenir (onMemberDeleted eşdeğeri).
 */
@Singleton
class PushRelay @Inject constructor(
    private val holder: FirebaseHolder,
    @ApplicationScope private val appScope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    fun relay(
        familyId: String,
        type: String,
        mealId: String,
        actorUid: String,
        actorName: String,
        plannedAtMillis: Long,
        opId: String,
    ) {
        if (!isReady()) return
        appScope.launch {
            runCatching {
                postJson(
                    PATH_NOTIFY,
                    JSONObject()
                        .put("familyId", familyId)
                        .put("type", type)
                        .put("mealId", mealId)
                        .put("actorUid", actorUid)
                        .put("actorName", actorName)
                        .put("plannedAtMillis", plannedAtMillis)
                        .put("opId", opId),
                )
            }
        }
    }

    /**
     * Aile **sahibi**, tüm üyelere (kendisi dahil) deneme bildirimi gönderir.
     * Her çağrıda benzersiz `opId` üretilir; böylece idempotency engellemez
     * ve test tekrar tekrar yapılabilir.
     */
    fun testNotification(familyId: String, actorUid: String, actorName: String) {
        if (!isReady()) return
        appScope.launch {
            runCatching {
                postJson(
                    PATH_NOTIFY,
                    JSONObject()
                        .put("familyId", familyId)
                        .put("type", TYPE_TEST)
                        .put("actorUid", actorUid)
                        .put("actorName", actorName)
                        .put("opId", "test_${System.currentTimeMillis()}_$actorUid"),
                )
            }
        }
    }

    /** Bir üye aileden çıkarıldığında hedefin aile bağlantısını sunucuda temizletir. */
    fun memberRemoved(familyId: String, targetUid: String) {
        if (!isReady()) return
        appScope.launch {
            runCatching {
                postJson(
                    PATH_MEMBER_REMOVED,
                    JSONObject()
                        .put("familyId", familyId)
                        .put("targetUid", targetUid),
                )
            }
        }
    }

    private fun isReady(): Boolean {
        return PushConfig.WORKER_URL.isNotBlank() && holder.isConfigured
    }

    private suspend fun postJson(path: String, body: JSONObject) = withContext(io) {
        val idToken = runCatching {
            holder.auth?.currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull() ?: return@withContext
        if (idToken.isBlank()) return@withContext

        val endpoint = PushConfig.WORKER_URL.trimEnd('/') + path
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 8_000
            conn.readTimeout = 12_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Authorization", "Bearer $idToken")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            conn.responseCode // isteği tetikle ve hattı tüket
            conn.inputStream?.close()
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val TYPE_MEAL_FED = "MEAL_FED"
        const val TYPE_MEAL_UNDONE = "MEAL_UNDONE"
        const val TYPE_MEAL_ACK = "MEAL_ACK"
        const val TYPE_TEST = "TEST"

        private const val PATH_NOTIFY = "/notify"
        private const val PATH_MEMBER_REMOVED = "/member-removed"
    }
}
