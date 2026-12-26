package com.aile.kedimama.ui.schedule

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aile.kedimama.core.toUserMessage
import com.aile.kedimama.data.model.FamilyState
import com.aile.kedimama.data.model.FeedingSchedule
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.repository.FamilyRepository
import com.aile.kedimama.data.repository.MealRepository
import com.aile.kedimama.data.repository.ScheduleRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Mama saatleri ekranı: saat ekle/sil/aç-kapat ve kesin alarm izni kartı.
 * Tüm değişiklikler Room + Firestore'a yazılır ve yerel alarmlar yeniden kurulur.
 */
data class ScheduleUiState(
    val loading: Boolean = true,
    val familyId: String? = null,
    val schedules: List<FeedingSchedule> = emptyList(),
    val exactAlarmGranted: Boolean = true,
    val isCloud: Boolean = false,
    val snackbar: String? = null,
    val error: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ScheduleViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val familyRepository: FamilyRepository,
    private val scheduleRepository: ScheduleRepository,
    private val mealRepository: MealRepository,
    private val holder: FirebaseHolder,
) : ViewModel() {

    private val transient = MutableStateFlow(ScheduleUiState())
    private val exactAlarmGranted = MutableStateFlow(checkExactAlarm())

    private fun checkExactAlarm(): Boolean {
        val am = context.getSystemService(AlarmManager::class.java) ?: return true
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    val uiState: StateFlow<ScheduleUiState> =
        familyRepository.observeState().flatMapLatest { state ->
            when (state) {
                is FamilyState.InFamily -> combine(
                    scheduleRepository.observeSchedules(state.family.id),
                    exactAlarmGranted,
                    transient,
                ) { schedules, alarm, t ->
                    t.copy(
                        loading = false,
                        familyId = state.family.id,
                        schedules = schedules,
                        exactAlarmGranted = alarm,
                        isCloud = holder.isConfigured,
                    )
                }
                is FamilyState.NotConfigured ->
                    flowOf(transient.value.copy(loading = false, isCloud = false))
                FamilyState.NoFamily ->
                    flowOf(transient.value.copy(loading = false))
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ScheduleUiState(),
        )

    fun refreshExactAlarmGranted() {
        exactAlarmGranted.value = checkExactAlarm()
    }

    /** Kesin alarm izni ekranını açar (Android 12+). */
    fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        runCatching {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun addSchedule(hour: Int, minute: Int, label: String) {
        mutate { current ->
            val id = "s${System.currentTimeMillis()}"
            current + FeedingSchedule(
                id = id,
                hour = hour,
                minute = minute,
                label = label.trim().ifEmpty { TimeLabel.of(hour, minute, current.size) },
                enabled = true,
                sortOrder = current.size,
            )
        }
    }

    fun toggleSchedule(schedule: FeedingSchedule) {
        mutate { current ->
            current.map {
                if (it.id == schedule.id) it.copy(enabled = !it.enabled) else it
            }
        }
    }

    /** Var olan bir mama saatini düzenler (saat/dakika/etiket) ve bugünün öğününü günceller. */
    fun editSchedule(scheduleId: String, hour: Int, minute: Int, label: String) {
        val fid = uiState.value.familyId ?: return
        val current = uiState.value.schedules
        val updated = current.map {
            if (it.id == scheduleId) {
                it.copy(
                    hour = hour,
                    minute = minute,
                    label = label.trim().ifEmpty { it.label },
                )
            } else {
                it
            }
        }
        if (updated == current) return
        viewModelScope.launch {
            runCatching {
                scheduleRepository.saveSchedules(fid, updated)
                val edited = updated.first { it.id == scheduleId }
                mealRepository.applyScheduleChange(fid, edited)
                mealRepository.ensureTodayAndTomorrow(fid)
            }
                .onSuccess { transient.update { it.copy(snackbar = "Mama saati güncellendi.") } }
                .onFailure { e -> transient.update { it.copy(error = e.toUserMessage()) } }
        }
    }

    fun deleteSchedule(scheduleId: String) {
        val fid = uiState.value.familyId ?: return
        viewModelScope.launch {
            runCatching { scheduleRepository.deleteSchedule(fid, scheduleId) }
                .onSuccess {
                    transient.update { it.copy(snackbar = "Mama saati silindi.") }
                    mealRepository.ensureToday(fid)
                }
                .onFailure { e -> transient.update { it.copy(error = e.toUserMessage()) } }
        }
    }

    private fun mutate(transform: (List<FeedingSchedule>) -> List<FeedingSchedule>) {
        val fid = uiState.value.familyId ?: return
        val current = uiState.value.schedules
        val updated = transform(current)
        if (updated == current) return
        viewModelScope.launch {
            runCatching {
                scheduleRepository.saveSchedules(fid, updated)
                mealRepository.ensureToday(fid)
            }
                .onSuccess {
                    transient.update { it.copy(snackbar = "Mama saatleri güncellendi.") }
                }
                .onFailure { e -> transient.update { it.copy(error = e.toUserMessage()) } }
        }
    }

    fun onSnackbarShown() = transient.update { it.copy(snackbar = null) }
    fun clearError() = transient.update { it.copy(error = null) }
}

/** Saat etiketi bulunamazsa "08:00 Öğün" türünde Türkçe varsayılan üretir. */
object TimeLabel {
    fun of(hour: Int, minute: Int, index: Int): String {
        val base = when {
            hour < 12 -> "Sabah"
            hour < 18 -> "Öğle"
            else -> "Akşam"
        }
        return "$base öğünü ${index + 1}"
    }
}