package com.aile.kedimama.data.remote

/**
 * Uygulama güncelleme bildiriminin (manifest) yayın adresi.
 *
 * Manifest, Firebase Hosting üzerinde `version.json` olarak yayınlanır ve
 * `tools/publish-update.ps1` betiğiyle otomatik güncellenir. İçinde sır yoktur.
 */
object UpdateConfig {
    const val MANIFEST_URL: String = "https://kedi-mama-takip.web.app/version.json"
}
