package it.atm.app.data.repository

import it.atm.app.auth.AccountManager
import it.atm.app.data.local.TokenDataStore
import it.atm.app.data.remote.rest.AtmRestClient
import it.atm.app.domain.model.AuthStatus
import it.atm.app.domain.repository.AuthRepository
import it.atm.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val tokenDataStore: TokenDataStore,
    private val accountManager: AccountManager,
    private val restClient: AtmRestClient
) : AuthRepository {

    private val _authStatus = MutableStateFlow<AuthStatus>(AuthStatus.Idle)
    override val authStatus: StateFlow<AuthStatus> = _authStatus.asStateFlow()

    override suspend fun login(userName: String, password: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            AppLogger.d("AUTH", "Signing in with app.atm.it")
            val deviceGuid = tokenDataStore.getDeviceGuid()
            restClient.signIn(userName.trim(), password, deviceGuid).fold(
                onSuccess = { response ->
                    val userId = response.userId
                    val resultCode = response.resultCode.orEmpty()
                    if (resultCode == "0" && !userId.isNullOrBlank()) {
                        tokenDataStore.saveUserId(userId)
                        _authStatus.value = AuthStatus.Authenticated(userId)
                        AppLogger.d("AUTH", "Signin successful userId=%s", userId)
                        Result.success(Unit)
                    } else {
                        val message = loginErrorMessage(resultCode)
                        AppLogger.w("AUTH", "Signin rejected: %s", message)
                        _authStatus.value = AuthStatus.Error(message)
                        Result.failure(RuntimeException(message))
                    }
                },
                onFailure = { e ->
                    val message = e.message ?: "Login failed"
                    _authStatus.value = AuthStatus.Error(message)
                    Result.failure(e)
                }
            )
        }

    override suspend fun checkAuthState() {
        withContext(Dispatchers.IO) {
            val userId = tokenDataStore.getUserId()
            val account = accountManager.getActiveAccount()
            if (userId.isNullOrBlank() || account == null) {
                _authStatus.value = AuthStatus.NeedsLogin
                return@withContext
            }
            if (account.email.isBlank()) {
                // Session import before the profile is known: nothing to validate.
                _authStatus.value = AuthStatus.Authenticated(userId)
                return@withContext
            }

            val result = restClient.isValid(account.email, userId, tokenDataStore.getDeviceGuid())
            _authStatus.value = when {
                result.getOrNull() == true -> AuthStatus.Authenticated(userId)
                result.isSuccess -> {
                    // The server explicitly says the account is no longer valid.
                    AppLogger.w("AUTH", "Session rejected by isValid")
                    AuthStatus.NeedsLogin
                }
                else -> {
                    // Offline/transient failure: keep the usable offline session.
                    AppLogger.w(
                        "AUTH",
                        "Session validation unavailable: %s",
                        result.exceptionOrNull()?.message
                    )
                    AuthStatus.Authenticated(userId)
                }
            }
        }
    }

    override fun invalidate() {
        _authStatus.value = AuthStatus.NeedsLogin
    }

    override suspend fun logout() {
        AppLogger.d("AUTH", "Logging out")
        _authStatus.value = AuthStatus.NeedsLogin
        tokenDataStore.clearAll()
    }

    private fun loginErrorMessage(resultCode: String): String = when (resultCode) {
        "1" -> "Invalid email or password. Check the details you entered and try again."
        "2" -> "This account was not found."
        "3" -> "This account is blocked."
        "4" -> "This account is not approved yet."
        "5" -> "This account is blacklisted."
        "" -> "Login failed: the server returned no result code."
        else -> "Login failed (code $resultCode)."
    }
}
