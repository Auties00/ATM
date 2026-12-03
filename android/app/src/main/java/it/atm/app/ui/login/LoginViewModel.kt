package it.atm.app.ui.login

import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import it.atm.app.data.local.SessionJson
import it.atm.app.data.local.TokenDataStore
import it.atm.app.data.remote.rest.AtmRestClient
import it.atm.app.domain.model.AuthStatus
import it.atm.app.domain.repository.AuthRepository
import it.atm.app.auth.AccountManager
import it.atm.app.auth.DuplicateAccountException

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import it.atm.app.util.AppLogger
import javax.inject.Inject

data class LoginUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val isAuthenticated: Boolean = false
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val tokenDataStore: TokenDataStore,
    private val accountManager: AccountManager,
    private val restClient: AtmRestClient
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.authStatus.collect { status ->
                when (status) {
                    is AuthStatus.Authenticated -> {
                        _uiState.update { it.copy(isLoading = false, isAuthenticated = true, error = null) }
                    }
                    is AuthStatus.Error -> {
                        _uiState.update { it.copy(isLoading = false, error = status.message) }
                    }
                    is AuthStatus.Idle, is AuthStatus.NeedsLogin -> {
                        _uiState.update { it.copy(isLoading = false, isAuthenticated = false) }
                    }
                }
            }
        }
        viewModelScope.launch { authRepository.checkAuthState() }
    }

    fun initiateLogin(context: Context, launcher: ActivityResultLauncher<Intent>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val authRequest = authRepository.buildAuthRequest()
                val authService = AuthorizationService(context)
                val authIntent = authService.getAuthorizationRequestIntent(authRequest)
                launcher.launch(authIntent)
                authService.dispose()
            } catch (e: Exception) {
                AppLogger.e("NAV","Login initiation failed: %s", e.message)
                _uiState.update { it.copy(isLoading = false, error = e.message ?: "Login failed") }
            }
        }
    }

    fun handleAuthResult(response: AuthorizationResponse?, exception: AuthorizationException?) {
        viewModelScope.launch {
            if (exception != null) {
                if (exception.type == AuthorizationException.TYPE_GENERAL_ERROR
                    && exception.code == AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW.code) {
                    _uiState.update { it.copy(isLoading = false) }
                } else {
                    _uiState.update {
                        it.copy(isLoading = false, error = exception.errorDescription ?: "Authentication failed")
                    }
                }
                return@launch
            }
            if (response != null) {
                _uiState.update { it.copy(isLoading = true, error = null) }
                try {
                    authRepository.exchangeCode(response)
                } catch (e: Exception) {
                    _uiState.update { it.copy(isLoading = false, error = e.message ?: "Token exchange failed") }
                }
            } else {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun importSession(json: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val session = try {
                    SessionJson.fromJson(json)
                } catch (e: Exception) {
                    AppLogger.e("NAV", "Session parse failed: %s", e.message)
                    _uiState.update { it.copy(isLoading = false, error = "Could not read session file: ${e.message}") }
                    return@launch
                }

                val auth = session.auth
                if (auth?.accessToken == null) {
                    _uiState.update { it.copy(isLoading = false, error = "Session file contains no access token") }
                    return@launch
                }

                if (accountManager.getActiveAccount() == null) {
                    accountManager.createPendingAccount()
                }

                tokenDataStore.saveTokens(
                    accessToken = auth.accessToken,
                    refreshToken = auth.refreshToken,
                    tokenType = auth.tokenType ?: "Bearer",
                    expiresAt = auth.expiresAt?.toLong() ?: (System.currentTimeMillis() + 3_600_000L)
                )
                session.deviceUid?.let { tokenDataStore.saveDeviceUid(it) }

                // If the imported access token is already expired, refresh it now so we can
                // surface the real outcome instead of silently landing back on the login screen.
                val expiresAt = tokenDataStore.getExpiresAt()
                if (expiresAt != null && expiresAt < System.currentTimeMillis()) {
                    AppLogger.d("NAV", "Imported token expired, attempting refresh")
                    try {
                        authRepository.refreshAccessToken()
                    } catch (e: Exception) {
                        AppLogger.e("NAV", "Refresh of imported session failed: %s", e.message)
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                error = "Imported session has expired and could not be refreshed: ${e.message}"
                            )
                        }
                        return@launch
                    }
                }

                val token = tokenDataStore.getAccessToken()
                if (token != null) {
                    val deviceUid = tokenDataStore.getDeviceUid()
                    restClient.fetchAccountProfile(token, deviceUid).getOrNull()?.let { profile ->
                        if (profile.email.isNotBlank()) {
                            accountManager.finalizePendingAccount(profile.email, profile.name, profile.surname)
                        }
                    }
                }
                authRepository.checkAuthState()
                _uiState.update { it.copy(isLoading = false) }
            } catch (e: DuplicateAccountException) {
                _uiState.update { it.copy(isLoading = false, error = e.message ?: "Account already exists") }
            } catch (e: Exception) {
                AppLogger.e("NAV", "Session import failed: %s", e.message)
                _uiState.update { it.copy(isLoading = false, error = "Import failed: ${e.message}") }
            }
        }
    }

    fun reportError(message: String) {
        _uiState.update { it.copy(isLoading = false, error = message) }
    }

    fun onResumed() {
        if (_uiState.value.isLoading && !_uiState.value.isAuthenticated) {
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}
