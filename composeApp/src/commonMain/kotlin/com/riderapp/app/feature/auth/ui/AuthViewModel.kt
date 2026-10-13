package com.riderapp.app.feature.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.auth.domain.AuthError
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.auth.domain.AuthUseCases
import com.riderapp.app.feature.auth.domain.ProfileUseCases
import com.riderapp.app.feature.auth.domain.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * ViewModel for authentication screens.
 * Exposes [AuthState] and handles auth operations with loading/error states.
 */
class AuthViewModel(
    private val authUseCases: AuthUseCases,
    private val profileUseCases: ProfileUseCases,
    private val logger: AppLogger,
) : ViewModel() {
    /** Current authentication state from the repository. */
    val authState: StateFlow<AuthState> = authUseCases.authState

    /** Current form-level error (separate from global auth state). */
    private val _formError = MutableStateFlow<String?>(null)
    val formError: StateFlow<String?> = _formError.asStateFlow()

    /** Whether an auth operation is in progress. */
    private val _isLoading = MutableStateFlow<Boolean>(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /** Current operation message for loading state. */
    private val _loadingMessage = MutableStateFlow<String>("")
    val loadingMessage: StateFlow<String> = _loadingMessage.asStateFlow()

    /** Clears the form error. */
    fun clearFormError() {
        _formError.value = null
    }

    /** Registers a new account. */
    fun register(
        email: String,
        password: String,
        confirmPassword: String,
        displayName: String?,
    ) {
        viewModelScope.launch {
            _formError.value = null
            if (password != confirmPassword) {
                _formError.value = "Passwords do not match"
                return@launch
            }
            _isLoading.value = true
            _loadingMessage.value = "Creating account…"
            val result = authUseCases.register(email, password, displayName)
            _isLoading.value = false
            if (result.isFailure) {
                _formError.value = mapAuthError(result.exceptionOrNull())
            }
        }
    }

    /** Signs in an existing account. */
    fun signIn(
        email: String,
        password: String,
    ) {
        viewModelScope.launch {
            _formError.value = null
            _isLoading.value = true
            _loadingMessage.value = "Signing in…"
            val result = authUseCases.signIn(email, password)
            _isLoading.value = false
            if (result.isFailure) {
                _formError.value = mapAuthError(result.exceptionOrNull())
            }
        }
    }

    /** Signs out the current user. */
    fun signOut() {
        viewModelScope.launch {
            _isLoading.value = true
            _loadingMessage.value = "Signing out…"
            authUseCases.signOut()
            _isLoading.value = false
        }
    }

    /** Sends a password reset email. */
    fun sendPasswordResetEmail(email: String) {
        viewModelScope.launch {
            _formError.value = null
            _isLoading.value = true
            _loadingMessage.value = "Sending reset email…"
            val result = authUseCases.sendPasswordResetEmail(email)
            _isLoading.value = false
            if (result.isFailure) {
                _formError.value = mapAuthError(result.exceptionOrNull())
            }
        }
    }

    /** Sends an email verification to the current user. */
    fun sendEmailVerification() {
        viewModelScope.launch {
            _formError.value = null
            _isLoading.value = true
            _loadingMessage.value = "Sending verification email…"
            val result = authUseCases.sendEmailVerification()
            _isLoading.value = false
            if (result.isFailure) {
                _formError.value = mapAuthError(result.exceptionOrNull())
            }
        }
    }

    /** Reloads the current user (e.g. to check email verification status). */
    fun reloadCurrentUser() {
        viewModelScope.launch {
            _isLoading.value = true
            _loadingMessage.value = "Checking verification status…"
            val result = authUseCases.reloadCurrentUser()
            _isLoading.value = false
            if (result.isFailure) {
                _formError.value = mapAuthError(result.exceptionOrNull())
            }
        }
    }

    /** Updates the current user's display name. */
    fun updateDisplayName(displayName: String) {
        viewModelScope.launch {
            _formError.value = null
            _isLoading.value = true
            _loadingMessage.value = "Updating profile…"
            val result = authUseCases.updateDisplayName(displayName)
            _isLoading.value = false
            if (result.isFailure) {
                _formError.value = mapAuthError(result.exceptionOrNull())
            }
        }
    }

    private fun mapAuthError(throwable: Throwable?): String =
        when (throwable) {
            is AuthError -> throwable.toUserMessage()
            else -> "Something went wrong. Please try again."
        }
}
