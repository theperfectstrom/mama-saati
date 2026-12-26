package com.aile.kedimama.data.update

import com.aile.kedimama.data.remote.UpdateConfig
import com.aile.kedimama.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Firebase Hosting'teki `version.json` bildirimini indirip ayrıştırır.
 *
 * Ağ/sunucu hatasında `null` döner ve **asla** güncellemeyi zorlamaz; böylece
 * çevrimdışıyken uygulama normal çalışmaya devam eder.
 */
@Singleton
class UpdateChecker @Inject constructor(
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    suspend fun fetch(): AppUpdateInfo? = withContext(io) {
        runCatching {
            val conn = URL(UpdateConfig.MANIFEST_URL).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "GET"
                conn.connectTimeout = 8_000
                conn.readTimeout = 12_000
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("Cache-Control", "no-cache")
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parse(JSONObject(text))
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun parse(root: JSONObject): AppUpdateInfo = AppUpdateInfo(
        enabled = root.optBoolean("enabled", false),
        versionCode = root.optInt("versionCode", 0),
        versionName = root.optString("versionName", ""),
        minVersionCode = root.optInt("minVersionCode", 0),
        notes = root.optString("notes").takeIf { it.isNotBlank() },
        release = artifact(root.optJSONObject("release")),
        debug = artifact(root.optJSONObject("debug")),
    )

    private fun artifact(obj: JSONObject?): UpdateArtifact? {
        obj ?: return null
        val url = obj.optString("url").takeIf { it.isNotBlank() } ?: return null
        return UpdateArtifact(
            url = url,
            sha256 = obj.optString("sha256").takeIf { it.isNotBlank() },
        )
    }
}
