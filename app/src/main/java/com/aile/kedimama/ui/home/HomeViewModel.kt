package com.aile.kedimama.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aile.kedimama.core.Clock
import com.aile.kedimama.core.DayWindow
import com.aile.kedimama.data.model.FamilyState
import com.aile.kedimama.data.model.Meal
import com.aile.kedimama.data.model.MealWithAcks
import com.aile.kedimama.data.model.Member
import com.aile.kedimama.data.model.PetSpecies
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.remote.NetworkMonitor
import com.aile.kedimama.data.repository.AuthRepository
import com.aile.kedimama.data.repository.FamilyRepository
import com.aile.kedimama.data.repository.MealRepository
import com.aile.kedimama.data.repository.MealClaimRepository
import com.aile.kedimama.data.model.MealClaimsSnapshot
import com.aile.kedimama.data.repository.ScheduleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Home ekranı durumu. */
data class HomeUiState(
    val loading: Boolean = true,
    val familyId: String? = null,
    val familyName: String = "",
    val catName: String = "",
    val species: PetSpecies = PetSpecies.DEFAULT,
    val members: List<Member> = emptyList(),
    val meals: List<MealWithAcks> = emptyList(),
    val scheduleLabels: Map<String, String> = emptyMap(),
    val pendingSyncCount: Int = 0,
    val isCloud: Boolean = false,
    val online: Boolean = true,
    val currentUid: String = "",
    val isOwner: Boolean = false,
    val isRefreshing: Boolean = false,
    val snackbar: String? = null,
    val claims: MealClaimsSnapshot = MealClaimsSnapshot(),
    val claimBusy: Set<String> = emptySet(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val mealRepository: MealRepository,
    private val mealClaims: MealClaimRepository,
    private val scheduleRepository: ScheduleRepository,
    private val authRepository: AuthRepository,
    private val holder: FirebaseHolder,
    private val networkMonitor: NetworkMonitor,
    private val clock: Clock,
) : ViewModel() {

    private val snackbar = MutableStateFlow<String?>(null)
    private val isRefreshing = MutableStateFlow(false)
    private val claimBusy = MutableStateFlow<Set<String>>(emptySet())
    private var refreshInFlight = false
    private var entered = false

    val uiState: StateFlow<HomeUiState> =
        familyRepository.observeState().flatMapLatest { state ->
            when (state) {
                is FamilyState.NoFamily -> flowOf(HomeUiState(loading = false))
                is FamilyState.InFamily -> readyFlow(
                    familyId = state.family.id,
                    familyName = state.family.name,
                    catName = state.family.catName,
                    species = state.family.species,
                    members = state.members,
                    currentUid = state.currentUid,
                    isOwner = state.isOwner,
                )
                is FamilyState.NotConfigured -> familyRepository.currentFamilyIdFlow()
                    .flatMapLatest { fid ->
                        if (fid == null) flowOf(HomeUiState(loading = false))
                        else readyFlow(
                            familyId = fid,
                            familyName = state.local.familyName,
                            catName = state.local.catName,
                            species = state.local.species,
                            members = emptyList(),
                            currentUid = "",
                            isOwner = true,
                        )
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState(),
        )

    private fun readyFlow(
        familyId: String,
        familyName: String,
        catName: String,
        species: PetSpecies,
        members: List<Member>,
        currentUid: String,
        isOwner: Boolean,
    ): Flow<HomeUiState> {
        val zone = clock.zone()
        val today = DayWindow.logicalDate(clock.now(), zone)
        val windowStart = DayWindow.windowStart(today, zone)
        val windowEnd = DayWindow.windowStart(today.plusDays(1), zone)
        val labels = scheduleRepository.observeSchedules(familyId)
            .map { schedules -> schedules.associate { s -> s.id to s.label } }
        return combine(
            mealRepository.observeMealsInWindow(familyId, windowStart, windowEnd),
            labels,
            mealRepository.pendingSyncCountFlow(),
            networkMonitor.onlineFlow,
        ) { meals, labels, pending, online ->
            HomeUiState(
                loading = false,
                familyId = familyId,
                familyName = familyName,
                catName = catName,
                species = species,
                members = members,
                meals = meals,
                scheduleLabels = labels,
                pendingSyncCount = pending,
                isCloud = holder.isConfigured,
                online = online,
                currentUid = currentUid,
                isOwner = isOwner,
            )
        }.combine(mealClaims.observe(familyId,listOf(today.toString(),today.plusDays(1).toString()))) { state, claims ->
            state.copy(claims=claims)
        }.combine(claimBusy) { state, busy -> state.copy(claimBusy=busy)
        }.combine(isRefreshing) { state, refreshing ->
            state.copy(isRefreshing = refreshing)
        }.combine(snackbar) { state, message ->
            state.copy(snackbar = message)
        }
    }

    /** Aile ekranına girildiğinde tek sefer: bugünün öğünlerini oluştur + sunucuyu tazele. */
    fun onEntered(familyId: String) {
        if (entered) return
        entered = true
        viewModelScope.launch {
            mealRepository.ensureToday(familyId)
            familyRepository.refreshSync()
            runCatching { scheduleRepository.loadSchedules(familyId) }
        }
    }

    /**
     * Aşağı çekerek yenile. Mevcut "tazeleme" akışını kullanır: sunucu
     * dinleyicilerini yeniden bağlar, bugünün öğünlerini garanti eder ve mama
     * saatlerini yeniden okur. Yenileme sürerken yeni istek başlatılmaz; hata
     * olursa mevcut veri korunur ve kısa bir mesaj gösterilir.
     */
    fun refresh() {
        if (refreshInFlight) return
        val familyId = uiState.value.familyId ?: return
        refreshInFlight = true
        isRefreshing.value = true
        viewModelScope.launch {
            try {
                familyRepository.refreshSync()
                mealRepository.ensureToday(familyId)
                runCatching { scheduleRepository.loadSchedules(familyId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbar.value = "Yenilenemedi. Bağlantınızı kontrol edip tekrar deneyin."
            } finally {
                refreshInFlight = false
                isRefreshing.value = false
            }
        }
    }

    fun markFedById(mealId: String) = mealAction { fid, identity ->
        mealRepository.markFed(fid, mealId, identity)
    }

    fun claimMeal(mealId:String,release:Boolean=false) {
        val state=uiState.value
        if(mealId in claimBusy.value)return
        if(!state.online || !state.claims.serverConfirmed){snackbar.value="Üstlenme için güncel sunucu bağlantısı gerekli.";return}
        val fid=state.familyId?:return
        claimBusy.update { it+mealId }
        viewModelScope.launch {
            try {
                val identity=authRepository.currentIdentity()?:return@launch
                snackbar.value=if(release)mealClaims.release(fid,mealId,identity.uid) else mealClaims.acquire(fid,mealId,identity.uid)
            }finally{claimBusy.update { it-mealId }}
        }
    }

    fun undoFedById(mealId: String) {
        viewModelScope.launch {
            val identity = authRepository.currentIdentity() ?: return@launch
            val fid = familyRepository.currentFamilyId() ?: return@launch
            val isOwner = uiState.value.isOwner
            val outcome = mealRepository.undoFed(fid, mealId, identity, isOwner)
            snackbar.value = outcome.message
        }
    }

    fun acknowledgeById(mealId: String) = mealAction { fid, identity ->
        mealRepository.acknowledge(fid, mealId, identity)
    }

    private fun mealAction(
        block: suspend (fid: String, identity: com.aile.kedimama.data.repository.Identity) -> com.aile.kedimama.data.repository.ActionOutcome,
    ) {
        viewModelScope.launch {
            val identity = authRepository.currentIdentity() ?: return@launch
            val fid = familyRepository.currentFamilyId() ?: return@launch
            snackbar.value = block(fid, identity).message
        }
    }

    fun onSnackbarShown() = snackbar.update { null }

    /** Görsel durum için kullanıcının bir öğünü geri alma yetkisi var mı? */
    fun canUndo(meal: Meal): Boolean =
        meal.status == com.aile.kedimama.data.model.MealStatus.FED &&
            (uiState.value.isOwner || meal.fedByUid == uiState.value.currentUid)
}
