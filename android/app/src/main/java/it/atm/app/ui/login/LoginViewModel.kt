package it.atm.app.ui.login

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

    /** Suppresses the authStatus collector while our own login flow is running. */
    private var loggingIn = false

    init {
        viewModelScope.launch {
            authRepository.authStatus.collect { status ->
                when (status) {
                    is AuthStatus.Authenticated -> {
                        if (!loggingIn) {
                            _uiState.update { it.copy(isLoading = false, isAuthenticated = true, error = null) }
                        }
                    }
                    is AuthStatus.Error -> {
                        _uiState.update { it.copy(isLoading = false, error = status.message) }
                    }
                    is AuthStatus.Idle, is AuthStatus.NeedsLogin -> {
                        if (!loggingIn) {
                            _uiState.update { it.copy(isLoading = false, isAuthenticated = false) }
                        }
                    }
                }
            }
        }
        viewModelScope.launch { authRepository.checkAuthState() }
    }

    fun login(userName: String, password: String) {
        val trimmed = userName.trim()
        if (trimmed.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(error = "Enter your email and password") }
            return
        }
        viewModelScope.launch {
            loggingIn = true
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                prepareAccountForLogin(trimmed)
                authRepository.login(trimmed, password).getOrThrow()
                finalizeAccountAfterLogin(fallbackEmail = trimmed)
                authRepository.checkAuthState()
                _uiState.update { it.copy(isLoading = false, isAuthenticated = true, error = null) }
            } catch (e: DuplicateAccountException) {
                _uiState.update { it.copy(isLoading = false, error = e.message ?: "Account already exists") }
            } catch (e: Exception) {
                AppLogger.e("NAV", "Login failed: %s", e.message)
                _uiState.update { it.copy(isLoading = false, error = e.message ?: "Login failed") }
            } finally {
                loggingIn = false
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
                if (auth?.userId.isNullOrBlank()) {
                    val message = if (auth?.legacyAccessToken != null) {
                        "This is an old OIDC session file. Those sessions no longer work — log in with email and password."
                    } else {
                        "Session file contains no user id"
                    }
                    _uiState.update { it.copy(isLoading = false, error = message) }
                    return@launch
                }

                prepareAccountForLogin(auth.userName.orEmpty())

                tokenDataStore.saveUserId(auth!!.userId!!)
                auth.deviceGuid?.let { tokenDataStore.saveDeviceGuid(it) }
                session.deviceUid?.let { tokenDataStore.saveDeviceUid(it) }

                finalizeAccountAfterLogin(fallbackEmail = auth.userName ?: "")
                authRepository.checkAuthState()
                _uiState.update { it.copy(isLoading = false, isAuthenticated = true, error = null) }
            } catch (e: DuplicateAccountException) {
                _uiState.update { it.copy(isLoading = false, error = e.message ?: "Account already exists") }
            } catch (e: Exception) {
                AppLogger.e("NAV", "Session import failed: %s", e.message)
                _uiState.update { it.copy(isLoading = false, error = "Import failed: ${e.message}") }
            }
        }
    }

    /**
     * Ensures the account that will receive the new userId is the right one.
     * Login must never write the new identity into whatever account happens to
     * be active: after a cancelled add-account sign-in, or after upgrading from
     * the OIDC build (accounts kept with userId == null), that would overwrite
     * another user's stored account. Reuse an existing account only when its
     * email matches the signing-in user; otherwise use a pending account that
     * finalizeAccountAfterLogin turns into a new row.
     */
    private suspend fun prepareAccountForLogin(email: String) {
        val activeId = accountManager.activeAccountId.value
        val active = accountManager.getActiveAccount()

        // The add-account sheet (and a first login) already owns a pending row;
        // keep it so finalizePendingAccount still reports duplicates instead of
        // silently merging into an existing account.
        if (active?.id == AccountManager.PENDING_ACCOUNT_ID) return

        val matching = if (email.isNotBlank()) {
            accountManager.accounts.value.firstOrNull {
                it.id != AccountManager.PENDING_ACCOUNT_ID &&
                    it.email.equals(email, ignoreCase = true)
            }
        } else null

        when {
            matching != null -> accountManager.switchTo(matching.id)
            active == null -> accountManager.createPendingAccount()
            // Upgrade/multi-account: never write the new identity into a stored
            // account that does not belong to the signing-in user.
            active.userId.isNullOrBlank() -> accountManager.createPendingAccount()
            // The pending row was deleted without resetting the active id (a
            // duplicate-account failure); recreate it so a retry does not target
            // an unrelated stored account.
            activeId == AccountManager.PENDING_ACCOUNT_ID -> accountManager.createPendingAccount()
            // Active account belongs to somebody else: never overwrite it.
            else -> accountManager.createPendingAccount()
        }
    }

    /**
     * Loads the new-API profile and finalizes the pending account (or refreshes
     * the details of an existing one).
     */
    private suspend fun finalizeAccountAfterLogin(fallbackEmail: String) {
        val userId = tokenDataStore.getUserId() ?: return
        val deviceGuid = tokenDataStore.getDeviceGuid()
        val profile = restClient.fetchProfileV2(userId, deviceGuid).getOrNull()

        val active = accountManager.getActiveAccount() ?: return
        val email = profile?.email?.takeIf { it.isNotBlank() } ?: fallbackEmail
        val name = profile?.firstName ?: profile?.name ?: ""
        val surname = profile?.lastName ?: profile?.surname ?: ""
        if (active.id == AccountManager.PENDING_ACCOUNT_ID) {
            accountManager.finalizePendingAccount(email, name, surname)
        } else {
            accountManager.updateActiveAccount {
                it.copy(
                    email = email.ifBlank { it.email },
                    name = name.ifBlank { it.name },
                    surname = surname.ifBlank { it.surname }
                )
            }
        }
    }

    fun reportError(message: String) {
        _uiState.update { it.copy(isLoading = false, error = message) }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}
