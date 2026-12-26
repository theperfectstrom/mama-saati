package com.aile.kedimama.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aile.kedimama.core.toUserMessage
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Kayıt / giriş. Bulut kapalıysa "isimle hızlı giriş" yerel kimlik oluşturur
 * ve kullanıcıya bulutun yapılandırılmadığı açıkça gösterilir.
 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val holder: FirebaseHolder,
) : ViewModel() {

    data class AuthUiState(
        val loading: Boolean = false,
        val error: String? = null,
        val isCloud: Boolean = false,
        val configNote: String = "",
    )

    private val _uiState = MutableStateFlow(
        AuthUiState(isCloud = holder.isConfigured, configNote = holder.configurationNote)
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var onSuccess: (() -> Unit)? = null

    fun onDone(callback: () -> Unit) {
        onSuccess = callback
    }

    /** "İsimle başla": bulut açıksa anonim Firebase hesabı, değilse yerel kimlik. */
    fun quickLogin(name: String) = launchAction { authRepository.loginWithName(name) }

    fun register(email: String, password: String, name: String) =
        launchAction { authRepository.registerWithEmail(email, password, name) }

    fun signIn(email: String, password: String) =
        launchAction { authRepository.signInWithEmail(email, password) }

    private fun launchAction(block: suspend () -> Unit) {
        if (_uiState.value.loading) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            runCatching { block() }
                .onSuccess { onSuccess?.invoke() }
                .onFailure { e ->
                    _uiState.update { it.copy(loading = false, error = e.toUserMessage()) }
                }
        }
    }

    fun clearError() = _uiState.update { it.copy(error = null) }
}