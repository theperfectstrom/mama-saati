package com.aile.kedimama.data.update

/** Belirli bir derleme türü (debug/release) için indirilecek paket. */
data class UpdateArtifact(
    val url: String,
    val sha256: String?,
)

/**
 * `version.json` içeriğinin ayrıştırılmış hâli.
 *
 * `release` ve `debug` paketleri **ayrı** verilir; Android aynı imzayla
 * imzalanmış bir kurulumun üzerine güncelleme kurulmasına izin verdiği için
 * debug imzalı kurulum yalnızca debug paketiyle güncellenebilir.
 */
data class AppUpdateInfo(
    val enabled: Boolean,
    val versionCode: Int,
    val versionName: String,
    val minVersionCode: Int,
    val notes: String?,
    val release: UpdateArtifact?,
    val debug: UpdateArtifact?,
) {
    /** Bu derleme türüne uygun paket (yoksa güncelleme sunulmaz). */
    fun artifactFor(isDebugBuild: Boolean): UpdateArtifact? =
        if (isDebugBuild) debug else release
}
