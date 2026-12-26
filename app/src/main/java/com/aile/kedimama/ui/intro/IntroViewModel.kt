package com.aile.kedimama.ui.intro

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aile.kedimama.data.prefs.UserPrefs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Tanıtım ekranı: ilk-kurulumda gösterildiğini kalıcı olarak işaretler. */
@HiltViewModel
class IntroViewModel @Inject constructor(
    private val prefs: UserPrefs,
) : ViewModel() {

    /** Bildirim izni bu cihazda daha önce soruldu mu? (İlk açılışta bir kez sorulur.) */
    val notificationPermissionAsked: StateFlow<Boolean> = prefs.notificationPermissionAsked
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Tanıtım bir daha gösterilmesin diye işaretler. */
    fun markSeen() {
        viewModelScope.launch { prefs.setIntroSeen() }
    }

    /** Bildirim izni soruldu olarak işaretler (tekrar sorulmasın). */
    fun markNotificationPermissionAsked() {
        viewModelScope.launch { prefs.setNotificationPermissionAsked() }
    }
}
