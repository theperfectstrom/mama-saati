package com.aile.kedimama.ui.members

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aile.kedimama.core.toUserMessage
import com.aile.kedimama.data.model.FamilyState
import com.aile.kedimama.data.model.Member
import com.aile.kedimama.data.remote.FirebaseHolder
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

/** Üye listesi ve davet kodu. */
data class MembersUiState(
    val loading: Boolean = true,
    val familyId: String? = null,
    val familyName: String = "",
    val catName: String = "",
    val members: List<Member> = emptyList(),
    val inviteCode: String = "",
    val currentUid: String = "",
    val isOwner: Boolean = false,
    val isCloud: Boolean = false,
    val snackbar: String? = null,
    val error: String? = null,
)

@HiltViewModel
class MembersViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val holder: FirebaseHolder,
) : ViewModel() {

    private val transient = MutableStateFlow(MembersUiState())
    val uiState: StateFlow<MembersUiState> =
        familyRepository.observeState().map { state ->
            when (state) {
                is FamilyState.InFamily -> {
                    val current = transient.value
                    current.copy(
                        loading = false,
                        familyId = state.family.id,
                        familyName = state.family.name,
                        catName = state.family.catName,
                        members = state.members,
                        inviteCode = state.family.inviteCode,
                        currentUid = state.currentUid,
                        isOwner = state.isOwner,
                        isCloud = holder.isConfigured,
                    )
                }
                is FamilyState.NotConfigured ->
                    transient.value.copy(loading = false, isCloud = false)
                FamilyState.NoFamily ->
                    transient.value.copy(loading = false)
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MembersUiState(),
        )

    /**
     * Bir üyenin hesabını kalıcı olarak siler (yalnızca sahip).
     *
     * Silme sunucuda yapılır; üye listesi dinleyici üzerinden yenilenir ve yerel
     * önbellek de temizlenir. Yetki sunucuda doğrulanır (arayüzde düğme gizli
     * olsa bile doğrudan çağrı reddedilir).
     */
    fun deleteMember(member: Member) {
        viewModelScope.launch {
            runCatching { familyRepository.deleteMemberAccount(member.uid) }
                .onSuccess {
                    transient.update {
                        it.copy(snackbar = "${member.displayName} adlı üyenin hesabı silindi.")
                    }
                }
                .onFailure { e -> transient.update { it.copy(error = e.toUserMessage()) } }
        }
    }

    /** Aileden ayrıl → aile ekranına yönlendirilir. */
    fun leaveFamily() {
        viewModelScope.launch {
            runCatching { familyRepository.leaveFamily() }
                .onSuccess { transient.update { it.copy(snackbar = "Aileden ayrıldınız.") } }
                .onFailure { e -> transient.update { it.copy(error = e.toUserMessage()) } }
        }
    }

    fun onSnackbarShown() = transient.update { it.copy(snackbar = null) }
    fun clearError() = transient.update { it.copy(error = null) }
}