package it.atm.app.domain.repository

import it.atm.app.domain.model.AuthStatus
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val authStatus: StateFlow<AuthStatus>

    /**
     * Signs in against the new app.atm.it REST API.
     * On success the userId is persisted; there is no access/refresh token.
     */
    suspend fun login(userName: String, password: String): Result<Unit>

    suspend fun checkAuthState()
    fun invalidate()
    suspend fun logout()
}
