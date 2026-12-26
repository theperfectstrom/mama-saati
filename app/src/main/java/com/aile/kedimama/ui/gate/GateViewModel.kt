package com.aile.kedimama.ui.gate

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aile.kedimama.data.model.FamilyState
import com.aile.kedimama.data.prefs.UserPrefs
import com.aile.kedimama.data.repository.AuthRepository
import com.aile.kedimama.data.repository.FamilyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Açılış yönlendiricisi: oturum + aile durumuna göre doğru ekrana götürür.
 * - Hiç oturum yoksa ve tanıtım görülmediyse → [Destination.INTRO]
 * - Oturum yok → [Destination.AUTH]
 * - Oturum var, aile yok → [Destination.FAMILY]
 * - Oturum + aile var → [Destination.HOME]
 */
@HiltViewModel
class GateViewModel @Inject constructor(
    authRepository: AuthRepository,
    familyRepository: FamilyRepository,
    prefs: UserPrefs,
) : ViewModel() {

    enum class Destination { INTRO, AUTH, FAMILY, HOME }

    data class GateUiState(
        val loading: Boolean = true,
        val destination: Destination? = null,
    )

    val uiState: StateFlow<GateUiState> =
        combine(
            authRepository.identityFlow,
            familyRepository.observeState(),
            prefs.introSeen,
        ) { identity, familyState, introSeen ->
            val destination = when {
                identity == null -> if (introSeen) Destination.AUTH else Destination.INTRO
                familyState is FamilyState.InFamily -> Destination.HOME
                familyState is FamilyState.NotConfigured && familyState.local.hasFamily -> Destination.HOME
                else -> Destination.FAMILY
            }
            GateUiState(loading = false, destination = destination)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = GateUiState(),
        )
}
