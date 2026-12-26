package com.aile.kedimama.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aile.kedimama.core.AppException
import com.aile.kedimama.di.AppEntryPoint
import dagger.hilt.android.EntryPointAccessors

/**
 * Çevrimdışı outbox kuyruğunu sunucuya boşaltır.
 *
 * - `NetworkType.CONNECTED` kısıtıyla kuyruğa alınır; bağlantı gelince çalışır.
 * - Ağ hâlâ yoksa [Result.retry] döner (WorkManager geri tepme ile tekrar dener).
 * - Kuyruk boşsa [SyncEngine.flush] anında "başarılı" döner (iş yükü yok).
 *
 * Worker Hilt graph'ına bağımlı olmamak için [AppEntryPoint] üzerinden
 * bağımlılıkları alır (hilt-worker eklentisi bağımlılığı eklenmedi).
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val entry = EntryPointAccessors.fromApplication(applicationContext, AppEntryPoint::class.java)
        val report = runCatching { entry.syncEngine().flush() }.getOrNull()
            ?: return Result.retry()

        return when {
            // Kuyruk sırasında ağ kesildi: bağlantı gelince tekrar.
            report.failed is AppException.Network -> Result.retry()
            else -> Result.success()
        }
    }
}