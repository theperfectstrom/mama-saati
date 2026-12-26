package com.aile.kedimama.data.remote

import com.aile.kedimama.core.AppException
import com.aile.kedimama.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Aile **sahibi** tarafından başka bir üyenin hesabının **kalıcı** silinmesi.
 *
 * Silme istemcide YAPILMAZ: Firebase Authentication hesabını silmek yönetici
 * yetkisi gerektirir. İstek, aile bağını temizleyen mevcut sunucu uç noktasına
 * (`/member-removed`) `deleteAccount = true` ile gönderilir; yetki ve silme
 * sunucuda (Cloudflare Worker → servis hesabı) yapılır. **APK içinde yönetici
 * kimlik bilgisi bulunmaz.**
 *
 * Sunucu yanıtı:
 *  - 2xx `{deleted:true}` → hesap (Auth + üyelik + profil) silindi.
 *  - 401 oturum geçersiz · 403 yetki yok / kendini silme / sahip korunur ·
 *    404 üye bulunamadı · 400 geçersiz istek · 500 hesap silinemedi.
 */
@Singleton
class AccountRemote @Inject constructor(
    private val holder: FirebaseHolder,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /** [targetUid] kullanıcısının hesabını kalıcı olarak siler. Başarısızsa [AppException] fırlatır. */
    suspend fun deleteMemberAccount(familyId: String, targetUid: String) = withContext(io) {
        if (!holder.isConfigured || PushConfig.WORKER_URL.isBlank()) {
            throw AppException.NotConfigured()
        }

        val idToken = runCatching {
            holder.auth?.currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull()
        if (idToken.isNullOrBlank()) {
            throw AppException.Auth("Oturumunuz doğrulanamadı. Lütfen tekrar giriş yapın.")
        }

        val endpoint = PushConfig.WORKER_URL.trimEnd('/') + PATH_MEMBER_REMOVED
        val body = JSONObject()
            .put("familyId", familyId)
            .put("targetUid", targetUid)
            .put("deleteAccount", true)

        val (status, responseText) = try {
            post(endpoint, idToken, body)
        } catch (e: AppException) {
            throw e
        } catch (e: Exception) {
            throw AppException.Network(e)
        }

        if (status !in 200..299) throw toAccountException(status, responseText)
    }

    private fun post(endpoint: String, idToken: String, body: JSONObject): Pair<Int, String> {
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Authorization", "Bearer $idToken")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return status to text
        } finally {
            conn.disconnect()
        }
    }

    private fun toAccountException(status: Int, responseText: String): AppException {
        val code = runCatching { JSONObject(responseText).optString("error") }.getOrDefault("")
        return when (code) {
            "owner_required" -> AppException.Rejected("Bu işlemi yalnızca aile sahibi yapabilir.")
            "self_delete_forbidden" -> AppException.Rejected("Sahip kendi hesabını bu yolla silemez.")
            "owner_protected" -> AppException.Rejected("Aile sahibinin hesabı bu yolla silinemez.")
            "member_not_found" ->
                AppException.Rejected("Kullanıcı bu ailede bulunamadı; liste yenilenmiş olabilir.")
            "auth_delete_failed" -> AppException.Rejected("Hesap silinemedi. Lütfen tekrar deneyin.")
            else -> when (status) {
                401 -> AppException.Auth("Oturumunuz doğrulanamadı. Lütfen tekrar giriş yapın.")
                403 -> AppException.Permission()
                404 -> AppException.Rejected("Kullanıcı bu ailede bulunamadı; liste yenilenmiş olabilir.")
                400 -> AppException.Rejected("Geçersiz silme isteği.")
                in 500..599 -> AppException.Rejected("Hesap silinemedi. Lütfen tekrar deneyin.")
                else -> AppException.Unknown("HTTP $status")
            }
        }
    }

    private companion object {
        const val PATH_MEMBER_REMOVED = "/member-removed"
    }
}
