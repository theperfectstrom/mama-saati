package com.aile.kedimama.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aile.kedimama.data.model.FamilyState
import com.aile.kedimama.data.model.Meal
import com.aile.kedimama.data.model.MealStatus
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.repository.FamilyRepository
import com.aile.kedimama.data.repository.MealRepository
import com.aile.kedimama.data.repository.ScheduleRepository
import com.aile.kedimama.core.Clock
import com.aile.kedimama.core.DayWindow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/** Geçmiş penceresi: Bugün / Son 7 gün / Son 30 gün. */
enum class HistoryPeriod(val label: String) {
    TODAY("Bugün"),
    WEEK("Son 7 gün"),
    MONTH("Son 30 gün"),
}

/** Rapor özeti. */
data class HistoryStats(
    val total: Int = 0,
    val fed: Int = 0,
    val late: Int = 0,
    val pending: Int = 0,
)

data class HistoryUiState(
    val loading: Boolean = true,
    val familyId: String? = null,
    val period: HistoryPeriod = HistoryPeriod.TODAY,
    val meals: List<Meal> = emptyList(),
    val scheduleLabels: Map<String, String> = emptyMap(),
    val stats: HistoryStats = HistoryStats(),
    val now: Instant = Instant.EPOCH,
    val isCloud: Boolean = false,
)

/**
 * Geçmiş ve raporlar. Veriler Room önbelleğinden türetilir; her yüklemede
 * sunucu tazelenir ve bugünün öğünleri garanti edilir.
 */
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val mealRepository: MealRepository,
    private val scheduleRepository: ScheduleRepository,
    private val clock: Clock,
    holder: FirebaseHolder,
) : ViewModel() {

    private val transient = MutableStateFlow(HistoryUiState())
    private var loadedFor: String? = null

    val uiState: StateFlow<HistoryUiState> = combine(
        familyRepository.observeState(),
        transient,
    ) { family, t ->
        val fid = when (family) {
            is FamilyState.InFamily -> family.family.id
            else -> null
        }
        t.copy(
            familyId = fid,
            isCloud = holder.isConfigured,
            loading = t.loading && fid != null,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HistoryUiState(),
    )

    /** Ekran açıldığında (ailesi değişmediyse) bir kez yükler. */
    fun onEntered(familyId: String) {
        if (loadedFor == familyId) return
        loadedFor = familyId
        load(familyId, transient.value.period)
    }

    fun setPeriod(period: HistoryPeriod) {
        val fid = uiState.value.familyId ?: return
        if (period == transient.value.period) {
            load(fid, period)
            return
        }
        load(fid, period)
    }

    /** 30 saniyede bir "şimdi"yi tazeleyerek gecikme durumlarını günceller. */
    fun tick() {
        val current = transient.value.copy(now = clock.now())
        transient.update {
            current.copy(stats = computeStats(current.meals, current.now))
        }
    }

    private fun load(familyId: String, period: HistoryPeriod) {
        viewModelScope.launch {
            transient.update { it.copy(loading = true, period = period) }
            runCatching {
                familyRepository.refreshSync()
                mealRepository.ensureToday(familyId)
                val (from, to) = ranges(period)
                val meals = mealRepository.historyWindow(familyId, from, to)
                val labels = scheduleRepository.loadSchedules(familyId)
                    .associate { it.id to it.label }
                val now = clock.now()
                HistoryUiState(
                    loading = false,
                    familyId = familyId,
                    period = period,
                    meals = meals,
                    scheduleLabels = labels,
                    stats = computeStats(meals, now),
                    now = now,
                    isCloud = transient.value.isCloud,
                )
            }.onSuccess { transient.value = it }
                .onFailure {
                    transient.update { state ->
                        state.copy(loading = false, meals = emptyList(), stats = HistoryStats())
                    }
                }
        }
    }

    private fun ranges(period: HistoryPeriod): Pair<LocalDate, LocalDate> {
        val today = DayWindow.logicalDate(clock.now(), clock.zone())
        return when (period) {
            HistoryPeriod.TODAY -> today to today
            HistoryPeriod.WEEK -> today.minusDays(6) to today
            HistoryPeriod.MONTH -> today.minusDays(29) to today
        }
    }

    private fun computeStats(meals: List<Meal>, now: Instant): HistoryStats {
        var fed = 0
        var late = 0
        var pending = 0
        for (meal in meals) {
            when {
                meal.status == MealStatus.FED -> fed++
                meal.effectiveStatus(now) == MealStatus.LATE -> late++
                else -> pending++
            }
        }
        return HistoryStats(total = meals.size, fed = fed, late = late, pending = pending)
    }
}