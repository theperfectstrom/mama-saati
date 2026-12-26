package com.aile.kedimama.notify

import android.content.BroadcastReceiver
import android.content.Context
import com.aile.kedimama.di.AppEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * BroadcastReceiver'lar Hilt ile doğrudan enjekte edilemediği için
 * [AppEntryPoint] üzerinden bağımlılıklara erişir. [runInBackground]
 * `goAsync()` ile receiver yaşamını korur ve işi arka plan kapsamında koşturur.
 *
 * Not: API 37'de `BroadcastReceiver.getApplicationContext()` kaldırıldığı için
 * uygulama bağlamı `onReceive`'teki [context] parametresinden alınır.
 */
internal fun runInBackground(
    receiver: BroadcastReceiver,
    context: Context,
    block: suspend (AppEntryPoint) -> Unit,
) {
    val pending = receiver.goAsync()
    val app = context.applicationContext
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        try {
            val entry = EntryPointAccessors.fromApplication(app, AppEntryPoint::class.java)
            block(entry)
        } catch (_: Throwable) {
            // Receiver arka plan işleri asla çökertmemeli; outbox/Room kalıcıdır.
        } finally {
            runCatching { pending.finish() }
        }
    }
}

/** [Context] üzerinden uygulama bileşenine erişim (Service/Worker için). */
internal fun Context.appEntry(): AppEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, AppEntryPoint::class.java)