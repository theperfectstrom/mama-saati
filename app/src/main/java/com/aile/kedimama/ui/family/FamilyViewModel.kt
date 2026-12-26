package com.aile.kedimama.ui.family

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aile.kedimama.core.toUserMessage
import com.aile.kedimama.data.model.FamilyState
import com.aile.kedimama.data.model.FeedingSchedule
import com.aile.kedimama.data.model.PetSpecies
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.repository.FamilyRepository
import com.aile.kedimama.data.repository.ScheduleRepository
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

/**
 * Aile oluştur / davet koduyla katıl.
 *
 * Aile oluşturulduğunda aç karnına da olsa kullanıcının kullanabileceği
 * örnek mama saatleri (Sabah 08:00, Akşam 20:00) otomatik eklenir;
 * böylece uygulama ilk açılışta dolu bir ekran sunar.
 */
@HiltViewModel
class FamilyViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val scheduleRepository: ScheduleRepository,
    private val holder: FirebaseHolder,
) : ViewModel() {

    data class FamilyUiState(
        val hasFamily: Boolean = false,
        val loading: Boolean = false,
        val error: String? = null,
        val isCloud: Boolean = false,
        val configNote: String = "",
    )

    private val transient = MutableStateFlow(FamilyUiState(isCloud = holder.isConfigured, configNote = holder.configurationNote))
    val uiState: StateFlow<FamilyUiState> =
        familyRepository.observeState().map { state ->
            when (state) {
                is FamilyState.InFamily -> FamilyUiState(
                    hasFamily = true,
                    loading = false,
                    isCloud = holder.isConfigured,
                    configNote = holder.configurationNote,
                )
                is FamilyState.NotConfigured -> FamilyUiState(
                    hasFamily = state.local.hasFamily,
                    loading = false,
                    isCloud = false,
                    configNote = holder.configurationNote,
                )
                is FamilyState.NoFamily -> transient.value.copy(hasFamily = false)
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = transient.value,
        )

    private var onDone: (() -> Unit)? = null
    fun onDone(callback: () -> Unit) { onDone = callback }

    fun createFamily(familyName: String, catName: String, species: PetSpecies) {
        if (transient.value.loading) return
        viewModelScope.launch {
            transient.update { it.copy(loading = true, error = null) }
            runCatching {
                val familyId = familyRepository.createFamily(familyName, catName, species)
                ensureDefaultSchedules(familyId)
            }
                .onSuccess { onDone?.invoke() }
                .onFailure { e ->
                    transient.update { it.copy(loading = false, error = e.toUserMessage()) }
                }
        }
    }

    fun joinByCode(code: String) {
        if (transient.value.loading) return
        viewModelScope.launch {
            transient.update { it.copy(loading = true, error = null) }
            runCatching { familyRepository.joinByCode(code) }
                .onSuccess {
                    val familyId = familyRepository.currentFamilyId() ?: return@onSuccess
                    runCatching { scheduleRepository.loadSchedules(familyId) }
                    onDone?.invoke()
                }
                .onFailure { e ->
                    transient.update { it.copy(loading = false, error = e.toUserMessage()) }
                }
        }
    }

    private suspend fun ensureDefaultSchedules(familyId: String) {
        val existing = scheduleRepository.loadSchedules(familyId)
        if (existing.isNotEmpty()) return
        val defaults = listOf(
            FeedingSchedule(id = "sabah", hour = 8, minute = 0, label = "Sabah maması", enabled = true, sortOrder = 0),
            FeedingSchedule(id = "aksam", hour = 20, minute = 0, label = "Akşam maması", enabled = true, sortOrder = 1),
        )
        scheduleRepository.saveSchedules(familyId, defaults)
    }

    fun clearError() = transient.update { it.copy(error = null) }
}