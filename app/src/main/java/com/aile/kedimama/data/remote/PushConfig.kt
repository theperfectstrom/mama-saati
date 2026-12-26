package com.aile.kedimama.data.remote

/**
 * Push göndericisi yapılandırması.
 *
 * Uygulama isteği bu adrese gönderir (`/notify`, `/member-removed`). Adres, bazı
 * mobil operatörlerin engellediği `*.workers.dev` yerine engellenmeyen bir Vercel
 * proxy'sini gösterir; proxy isteği doğrulamayı yapan Cloudflare Worker'a iletir.
 * APK içinde sır yoktur (yetki Firebase ID token'ı ile sunucuda doğrulanır).
 */
object PushConfig {
    const val WORKER_URL: String = "https://push-relay-vercel.vercel.app/api"
}
