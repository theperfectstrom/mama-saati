package com.aile.kedimama

import android.app.Application
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.aile.kedimama.di.AppEntryPoint
import com.aile.kedimama.work.ReminderRefreshWorker
import com.aile.kedimama.work.SyncWorker
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

@HiltAndroidApp
class KediMamaApp : Application() {

    override fun onCreate() {
        super.onCreate()

        val entry = EntryPointAccessors.fromApplication(this, AppEntryPoint::class.java)
        val workManager = WorkManager.getInstance(this)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        // 1) Bildirim kanalları (POST_NOTIFICATIONS izni UI'da istenir).
        runCatching { entry.notificationChannels().ensure() }

        // 2) Outbox'ı boşaltan periyodik iş: yalnız bağlantı varken çalışır.
        val syncConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        workManager.enqueueUniquePeriodicWork(
            SYNC_PERIODIC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(syncConstraints)
                .build(),
        )

        // 3) Alarm güvenlik ağı: periyodik olarak bugünü/yarını sağlar ve alarmları onarır.
        workManager.enqueueUniquePeriodicWork(
            REFRESH_PERIODIC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderRefreshWorker>(6, TimeUnit.HOURS)
                .setInitialDelay(1, TimeUnit.HOURS)
                .build(),
        )

        // 4) Ağa döner dönmez bekleyen işlemleri hemen dene (anlık senkron).
        appScope.launch {
            entry.networkMonitor().onlineFlow.collect { online ->
                if (online) {
                    workManager.enqueueUniqueWork(
                        SYNC_IMMEDIATE_NAME,
                        ExistingWorkPolicy.KEEP,
                        OneTimeWorkRequestBuilder<SyncWorker>()
                            .setConstraints(syncConstraints)
                            .build(),
                    )
                }
            }
        }

        // 5) FCM token'ını aile üyesi belgesine kaydet. Giriş yapıldığında ve
        //    aileye katılınca da yeniden denenir (kimlik değişimini izler).
        appScope.launch { entry.fcmTokenRegistrar().syncNow() }
        appScope.launch {
            entry.authRepository().identityFlow.collect { identity ->
                if (identity != null && identity.uid.isNotEmpty()) {
                    entry.fcmTokenRegistrar().syncNow()
                    // Açılışta bulut dinleyicilerini geri kur: uygulama yeniden
                    // açıldığında canlı senkron da yeniden başlasın.
                    runCatching { entry.familyRepository().refreshSync() }
                    // Kimlik hazır olduktan SONRA öğünleri sağla ve kuyruğu boşalt:
                    // Firestore yazıları oturum gerektirdiğinden bu adım burada yapılır
                    // (aksi halde açılışta öğünler sunucuya yazılamayabilir).
                    val fid = entry.prefs().familyId.first()
                    if (fid != null) {
                        runCatching {
                            entry.mealRepository().cleanupOrphanMeals(fid)
                            entry.mealRepository().ensureTodayAndTomorrow(fid)
                            entry.mealRepository().reconcileScheduleTimes(fid)
                            entry.syncEngine().flush()
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val SYNC_PERIODIC_NAME = "sync_outbox_periodic"
        private const val SYNC_IMMEDIATE_NAME = "sync_outbox_immediate"
        private const val REFRESH_PERIODIC_NAME = "reminder_refresh_periodic"
    }
}