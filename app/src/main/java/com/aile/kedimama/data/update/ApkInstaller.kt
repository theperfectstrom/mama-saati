package com.aile.kedimama.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.aile.kedimama.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * APK'yı indirir, (varsa) sha256 ile doğrular ve Android'in kurulum ekranını açar.
 *
 * Not: Android, kullanıcı onayı olmadan sessiz kuruluma izin vermez; bu yüzden
 * "otomatik güncelleme" = otomatik indir + tek dokunuşla kur.
 */
@Singleton
class ApkInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /** Kullanıcı bu uygulamaya "bilinmeyen kaynak" izni verdi mi? */
    fun canInstall(): Boolean = runCatching {
        context.packageManager.canRequestPackageInstalls()
    }.getOrDefault(true)

    /** Bilinmeyen kaynak izni ayarını açar (API 26+). */
    fun openInstallPermissionSettings() {
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    suspend fun download(artifact: UpdateArtifact, onProgress: (Int) -> Unit): File =
        withContext(io) {
            val dir = File(context.filesDir, "updates").apply { mkdirs() }
            val target = File(dir, "mama-pati-update.apk")
            if (target.exists()) target.delete()

            val conn = URL(artifact.url).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.instanceFollowRedirects = true
                if (conn.responseCode !in 200..299) {
                    throw IOException("İndirme başarısız (HTTP ${conn.responseCode})")
                }
                val total = conn.contentLengthLong
                onProgress(0)
                conn.inputStream.use { input ->
                    FileOutputStream(target).use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var read: Int
                        var done = 0L
                        var lastPercent = 0
                        while (input.read(buffer).also { read = it } != -1) {
                            out.write(buffer, 0, read)
                            done += read
                            if (total > 0) {
                                val percent = ((done * 100) / total).toInt().coerceIn(0, 100)
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress(percent)
                                }
                            }
                        }
                        out.flush()
                    }
                }
            } finally {
                conn.disconnect()
            }

            val expected = artifact.sha256
            if (expected != null && !target.sha256Hex().equals(expected, ignoreCase = true)) {
                target.delete()
                throw IOException("İndirilen dosya doğrulanamadı")
            }
            target
        }

    fun install(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun File.sha256Hex(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
