package com.aile.kedimama.ui.meal

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aile.kedimama.data.model.AckStatusRow
import com.aile.kedimama.data.model.FamilyState
import com.aile.kedimama.data.model.MealStatus
import com.aile.kedimama.data.model.MealWithAcks
import com.aile.kedimama.data.model.PetSpecies
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.repository.AuthRepository
import com.aile.kedimama.data.repository.FamilyRepository
import com.aile.kedimama.data.repository.Identity
import com.aile.kedimama.data.repository.MealRepository
import com.aile.kedimama.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Bildirim/derin bağlantıdan açılan tek öğün detayı. */
data class MealDetailUiState(
    val familyId: String,
    val mealId: String,
    val meal: MealWithAcks? = null,
    val ackStatus: List<AckStatusRow> = emptyList(),
    val currentUid: String = "",
    val isOwner: Boolean = false,
    val species: PetSpecies = PetSpecies.DEFAULT,
    val petName: String = "",
    val isCloud: Boolean = false,
    val snackbar: String? = null,
)

@HiltViewModel
class MealDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val mealRepository: MealRepository,
    private val authRepository: AuthRepository,
    private val familyRepository: FamilyRepository,
    private val holder: FirebaseHolder,
) : ViewModel() {

    private val familyId: String = checkNotNull(savedStateHandle[Routes.ARG_FAMILY_ID])
    private val mealId: String = checkNotNull(savedStateHandle[Routes.ARG_MEAL_ID])

    private val snackbar = MutableStateFlow<String?>(null)
    private val familyState = MutableStateFlow<FamilyState?>(null)

    init {
        viewModelScope.launch {
            familyRepository.observeState().collect { familyState.value = it }
        }
    }

    val uiState: StateFlow<MealDetailUiState> = combine(
        mealRepository.observeMeal(mealId),
        mealRepository.observeAckStatus(familyId, mealId),
        familyState,
        authRepository.identityFlow,
    ) { meal, ackStatus, famState, identity ->
        val currentUid = identity?.uid ?: ""
        val isOwner = when (famState) {
            is FamilyState.InFamily ->
                famState.family.id == familyId && famState.family.ownerUid == currentUid
            is FamilyState.NotConfigured -> currentUid.isNotEmpty() // yerel aile sahibi
            else -> false
        }
        val species = when (famState) {
            is FamilyState.InFamily -> famState.family.species
            else -> PetSpecies.DEFAULT
        }
        val petName = when (famState) {
            is FamilyState.InFamily -> famState.family.catName
            is FamilyState.NotConfigured -> famState.local.catName
            else -> ""
        }
        MealDetailUiState(
            familyId = familyId,
            mealId = mealId,
            meal = meal,
            ackStatus = ackStatus,
            currentUid = currentUid,
            isOwner = isOwner,
            species = species,
            petName = petName.ifBlank { species.label },
            isCloud = holder.isConfigured,
            snackbar = snackbar.value,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MealDetailUiState(familyId = familyId, mealId = mealId),
    )

    fun markFed() = action { state -> mealRepository.markFed(state.familyId, state.mealId, current()) }
    fun undoFed() = action { state -> mealRepository.undoFed(state.familyId, state.mealId, current(), state.isOwner) }
    fun acknowledge() = action { state -> mealRepository.acknowledge(state.familyId, state.mealId, current()) }

    private suspend fun current(): Identity =
        authRepository.currentIdentity() ?: Identity("", "Kullanıcı", false)

    private fun action(block: suspend (MealDetailUiState) -> com.aile.kedimama.data.repository.ActionOutcome) {
        viewModelScope.launch {
            snackbar.value = block(uiState.value).message
        }
    }

    fun canUndo(): Boolean {
        val state = uiState.value
        val meal = state.meal?.meal ?: return false
        return meal.status == MealStatus.FED && (state.isOwner || meal.fedByUid == state.currentUid)
    }

    fun onSnackbarShown() = snackbar.update { null }
}