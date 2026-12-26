package com.aile.kedimama.data.remote

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.messaging.FirebaseMessaging
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Firebase örneklerini güvenli biçimde tutar.
 *
 * `google-services.json` gerçek proje ile değiştirilmediyse (yer tutucu),
 * [isConfigured] `false` olur ve uygulama **yalnızca yerel modda** çalışır.
 * Bu durum kullanıcıya arayüzde açıkça bildirilir; hiçbir zaman sessizce
 * "senkronize" gibi gösterilmez.
 */
@Singleton
class FirebaseHolder @Inject constructor() {

    val app: FirebaseApp? = runCatching { FirebaseApp.getInstance() }.getOrNull()

    val auth: FirebaseAuth? = runCatching { FirebaseAuth.getInstance() }.getOrNull()

    val functions: FirebaseFunctions? = runCatching { FirebaseFunctions.getInstance() }.getOrNull()

    val messaging: FirebaseMessaging? = runCatching { FirebaseMessaging.getInstance() }.getOrNull()

    val firestore: FirebaseFirestore? = runCatching {
        FirebaseFirestore.getInstance().apply {
            // Çevrimdışı kalıcı önbellek: internet yokken son bilinen durum okunur.
            firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(
                    PersistentCacheSettings.newBuilder().build()
                )
                .build()
        }
    }.getOrNull()

    /** Yer tutucu proje kimliği mi? */
    private val projectId: String? = app?.options?.projectId

    val isConfigured: Boolean =
        app != null && !projectId.isNullOrBlank() && !projectId.contains("placeholder")

    /** Kullanıcıya gösterilecek yapılandırma durumu. */
    val configurationNote: String
        get() = if (isConfigured) {
            "Bulut senkronizasyonu etkin"
        } else {
            "Bulut servisi (Firebase) yapılandırılmadı — uygulama yalnızca bu cihazda çalışıyor"
        }

    @Suppress("unused")
    private fun memoryCacheOnly() = MemoryCacheSettings.newBuilder().build()
}
