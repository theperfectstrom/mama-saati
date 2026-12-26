package com.aile.kedimama.ui.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aile.kedimama.BuildConfig
import com.aile.kedimama.data.update.ApkInstaller
import com.aile.kedimama.data.update.AppUpdateInfo
import com.aile.kedimama.data.update.UpdateArtifact
import com.aile.kedimama.data.update.UpdateChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * Uygulama sürüm denetimi ve güncelleme akışı.
 *
 * - `minVersionCode` > kurulu sürüm → **zorunlu** (uygulama kilitlenir).
 * - `versionCode` > kurulu sürüm → **isteğe bağlı** pencere.
 * - Ağ hatasında hiçbir şey yapılmaz (uygulama normal çalışır).
 */
@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val checker: UpdateChecker,
    private val installer: ApkInstaller,
) : ViewModel() {

    sealed interface State {
        data object Idle : State
        data object Current : State
        data class Optional(val info: AppUpdateInfo) : State
        data class Forced(val info: AppUpdateInfo) : State
        data class Downloading(val info: AppUpdateInfo, val progress: Int, val forced: Boolean) : State
        data class Ready(
            val info: AppUpdateInfo,
            val file: File,
            val forced: Boolean,
            val needsPermission: Boolean,
        ) : State

        data class Failed(val info: AppUpdateInfo, val forced: Boolean, val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    val installedVersionName: String = BuildConfig.VERSION_NAME

    private var info: AppUpdateInfo? = null
    private var artifact: UpdateArtifact? = null
    private var forced = false
    private var dismissedOptionalCode = -1
    private var downloadJob: Job? = null
    private var refreshing = false

    /**
     * Sunucudaki sürüm bildirimini tazeler. Ağ hatasında mevcut durum korunur
     * (çevrimdışıyken uygulama asla kilitlenmez). Eşzamanlı çağrılar tekilleştirilir.
     */
    fun refresh() {
        if (refreshing || _state.value is State.Downloading) return
        refreshing = true
        viewModelScope.launch {
            try {
                val fetched = checker.fetch() ?: return@launch // ağ yok: mevcut durumu koru
                if (!fetched.enabled || fetched.versionCode <= BuildConfig.VERSION_CODE) {
                    _state.value = State.Current
                    return@launch
                }
                val art = fetched.artifactFor(BuildConfig.DEBUG)
                    ?: run { _state.value = State.Current; return@launch }

                info = fetched
                artifact = art
                forced = BuildConfig.VERSION_CODE < fetched.minVersionCode

                when {
                    forced -> {
                        _state.value = State.Forced(fetched)
                        startDownload()
                    }
                    fetched.versionCode != dismissedOptionalCode -> _state.value = State.Optional(fetched)
                    else -> _state.value = State.Current
                }
            } finally {
                refreshing = false
            }
        }
    }

    fun startDownload() {
        val fetched = info ?: return
        val art = artifact ?: return
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            _state.value = State.Downloading(fetched, 0, forced)
            runCatching {
                installer.download(art) { percent ->
                    _state.value = State.Downloading(fetched, percent, forced)
                }
            }
                .onSuccess { file ->
                    _state.value = State.Ready(
                        info = fetched,
                        file = file,
                        forced = forced,
                        needsPermission = !installer.canInstall(),
                    )
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    _state.value = State.Failed(fetched, forced, error.message ?: "İndirme başarısız oldu")
                }
        }
    }

    fun install() {
        val ready = _state.value as? State.Ready ?: return
        if (!installer.canInstall()) {
            installer.openInstallPermissionSettings()
            return
        }
        runCatching { installer.install(ready.file) }
            .onFailure { _state.value = State.Failed(ready.info, ready.forced, "Kurulum başlatılamadı") }
    }

    /** İsteğe bağlı pencereyi kapatır (zorunlu durumda çağrılmaz). */
    fun dismiss() {
        val current = _state.value
        if (current is State.Optional) dismissedOptionalCode = current.info.versionCode
        _state.value = State.Current
    }

    /**
     * Uygulama öne geldiğinde çağrılır: bekleyen bir indirme/kurulum yoksa sürümü
     * tazeler (arka plandayken yayınlanan **zorunlu** güncelleme de yakalanır) ve
     * kurulum izni verilmişse "İzin ver" adımını atlar.
     */
    fun onResume() {
        when (val current = _state.value) {
            is State.Ready -> if (current.needsPermission && installer.canInstall()) {
                _state.value = current.copy(needsPermission = false)
            }
            // İndirme/kurulum/zorunlu akış sürerken dokunma.
            is State.Downloading, is State.Forced, is State.Failed -> Unit
            // Idle / Current / Optional: sunucuyu yeniden denetle.
            else -> refresh()
        }
    }
}
