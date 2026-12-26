package com.aile.kedimama.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aile.kedimama.core.toUserMessage
import com.aile.kedimama.data.model.FamilyState
import com.aile.kedimama.data.model.PetSpecies
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.remote.PushRelay
import com.aile.kedimama.data.repository.AuthRepository
import com.aile.kedimama.data.repository.FamilyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Ayarlar: aile bilgisi, bildirim tercihi, çıkış, yapılandırma durumu. */
data class SettingsUiState(
    val loading: Boolean = true,
    val familyId: String? = null,
    val familyName: String = "",
    val catName: String = "",
    val species: PetSpecies = PetSpecies.DEFAULT,
    val inviteCode: String = "",
    val currentUid: String = "",
    val isOwner: Boolean = false,
    val myName: String = "",
    val myNotificationsEnabled: Boolean = true,
    val isCloud: Boolean = false,
    val configNote: String = "",
    val snackbar: String? = null,
    val error: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val authRepository: AuthRepository,
    private val pushRelay: PushRelay,
    holder: FirebaseHolder,
) : ViewModel() {

    private val transient = MutableStateFlow(
        SettingsUiState(isCloud = holder.isConfigured, configNote = holder.configurationNote)
    )
    val uiState: StateFlow<SettingsUiState> =
        familyRepository.observeState().map { state ->
            when (state) {
                is FamilyState.InFamily -> {
                    val current = transient.value
                    current.copy(
                        loading = false,
                        familyId = state.family.id,
                        familyName = state.family.name,
                        catName = state.family.catName,
                        species = state.family.species,
                        inviteCode = state.family.inviteCode,
                        currentUid = state.currentUid,
                        isOwner = state.isOwner,
                        myName = state.currentMember?.displayName ?: "",
                        myNotificationsEnabled = state.currentMember?.notificationsEnabled ?: true,
                        isCloud = holder.isConfigured,
                        configNote = holder.configurationNote,
                    )
                }
                is FamilyState.NotConfigured -> transient.value.copy(
                    loading = false,
                    isCloud = false,
                    configNote = holder.configurationNote,
                )
                FamilyState.NoFamily -> transient.value.copy(loading = false)
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = transient.value,
        )

    fun updateFamilyInfo(familyName: String, catName: String, species: PetSpecies) {
        if (familyName.isBlank() || catName.isBlank()) return
        viewModelScope.launch {
            runCatching {
                familyRepository.updateFamilyInfo(familyName.trim(), catName.trim(), species)
                familyRepository.refreshSync()
            }
                .onSuccess { transient.update { it.copy(snackbar = "Aile bilgisi güncellendi.") } }
                .onFailure { e -> transient.update { it.copy(error = e.toUserMessage()) } }
        }
    }

    /** Üyenin kendi görünen adını günceller. */
    fun updateMyName(newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            transient.update { it.copy(error = "İsim boş olamaz.") }
            return
        }
        viewModelScope.launch {
            runCatching { familyRepository.updateMyDisplayName(trimmed) }
                .onSuccess { transient.update { it.copy(snackbar = "İsmin güncellendi.") } }
                .onFailure { e -> transient.update { it.copy(error = e.toUserMessage()) } }
        }
    }

    fun setMyNotifications(enabled: Boolean) {
        val uid = uiState.value.currentUid
        if (uid.isEmpty()) return
        viewModelScope.launch {
            runCatching { familyRepository.setMemberNotifications(uid, enabled) }
                .onSuccess { transient.update { it.copy(myNotificationsEnabled = enabled) } }
                .onFailure { e -> transient.update { it.copy(error = e.toUserMessage()) } }
        }
    }

    /**
     * Aile sahibi, tüm üyelere (kendisi dahil) deneme bildirimi gönderir.
     * Amaç: bildirim zincirinin herkeste çalıştığını doğrulamak.
     */
    fun sendTestNotification() {
        val state = uiState.value
        val familyId = state.familyId
        val uid = state.currentUid
        if (familyId.isNullOrBlank() || uid.isBlank()) return
        if (!state.isOwner) {
            transient.update { it.copy(error = "Bu özellik yalnızca aile sahibi içindir.") }
            return
        }
        if (!state.isCloud) {
            transient.update { it.copy(error = "Test bildirimi için bulut bağlantısı gerekli.") }
            return
        }
        val actorName = state.myName.ifBlank { "Bir aile üyesi" }
        pushRelay.testNotification(familyId, uid, actorName)
        transient.update {
            it.copy(snackbar = "Test bildirimi gönderildi; tüm üyelere (sen dahil) ulaşacak.")
        }
    }

    /** Oturumu kapatır ve aile tercihini temizler; Gate ekranı doğru yere yönlendirir. */
    fun signOut() {
        viewModelScope.launch {
            runCatching {
                authRepository.signOut()
                familyRepository.clearPrefs()
            }
        }
    }

    fun onSnackbarShown() = transient.update { it.copy(snackbar = null) }
    fun clearError() = transient.update { it.copy(error = null) }
}