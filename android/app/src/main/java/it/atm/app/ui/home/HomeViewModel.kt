package it.atm.app.ui.home

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import it.atm.app.data.local.ArtworkFile
import it.atm.app.data.local.ArtworkImportException
import it.atm.app.data.local.PassArtworkStore
import it.atm.app.data.local.ProfileDataStore
import it.atm.app.data.local.SettingsStore
import it.atm.app.data.local.SessionJson
import it.atm.app.data.local.SessionAuth
import it.atm.app.data.local.SessionSubscription
import it.atm.app.data.local.SubscriptionDataStore
import it.atm.app.data.local.TokenDataStore
import it.atm.app.data.local.db.SubscriptionEntity
import it.atm.app.data.remote.rest.AccountProfileResponse
import it.atm.app.data.remote.rest.AtmRestClient
import it.atm.app.data.remote.rest.Ticket
import it.atm.app.domain.model.AuthStatus
import it.atm.app.domain.model.UserProfile
import it.atm.app.domain.repository.AuthRepository
import it.atm.app.domain.repository.SubscriptionRepository
import it.atm.app.domain.repository.TicketRepository
import it.atm.app.auth.AccountManager
import it.atm.app.auth.DuplicateAccountException

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import it.atm.app.util.AppLogger
import java.io.IOException
import java.util.zip.ZipException
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val ticketRepository: TicketRepository,
    private val tokenDataStore: TokenDataStore,
    private val subscriptionDataStore: SubscriptionDataStore,
    private val accountManager: AccountManager,
    private val restClient: AtmRestClient,
    private val profileDataStore: ProfileDataStore,
    private val settingsStore: SettingsStore,
    private val artworkStore: PassArtworkStore
) : ViewModel() {

    val openPassOnNfc: StateFlow<Boolean> = settingsStore.openPassOnNfc
    fun setOpenPassOnNfc(enabled: Boolean) = settingsStore.setOpenPassOnNfc(enabled)

    val artwork = artworkStore.artwork

    private val _isImportingArtwork = MutableStateFlow(false)
    val isImportingArtwork: StateFlow<Boolean> = _isImportingArtwork.asStateFlow()

    fun importArtwork(uri: Uri) {
        if (_isImportingArtwork.value) return
        _isImportingArtwork.value = true
        viewModelScope.launch {
            _snackbar.value = try {
                val count = artworkStore.import(uri)
                val total = ArtworkFile.entries.size
                when (count) {
                    0 -> SnackbarMessage("No official artwork found in that file")
                    total -> SnackbarMessage("Official artwork imported", isError = false)
                    else -> SnackbarMessage("Imported $count of $total artwork files", isError = false)
                }
            } catch (e: ZipException) {
                SnackbarMessage("That file is not an APK or a zip")
            } catch (e: ArtworkImportException) {
                SnackbarMessage(e.message.orEmpty())
            } catch (e: IOException) {
                AppLogger.e("Artwork", "Import failed: %s", e)
                SnackbarMessage("Could not import the artwork. Check the free space on your phone")
            } catch (e: SecurityException) {
                SnackbarMessage("Could not open the selected file")
            } finally {
                _isImportingArtwork.value = false
            }
        }
    }

    fun removeArtwork() {
        viewModelScope.launch { artworkStore.remove() }
    }

    val accounts = accountManager.accounts
    val activeAccountId = accountManager.activeAccountId

    private val _subscriptions = MutableStateFlow<List<SubscriptionEntity>>(emptyList())
    val subscriptions: StateFlow<List<SubscriptionEntity>> = _subscriptions.asStateFlow()

    private val _tickets = MutableStateFlow<List<Ticket>>(emptyList())
    val tickets: StateFlow<List<Ticket>> = _tickets.asStateFlow()

    private val _isTicketsLoading = MutableStateFlow(false)
    val isTicketsLoading: StateFlow<Boolean> = _isTicketsLoading.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    data class SnackbarMessage(val text: String, val isError: Boolean = true, val id: Long = System.nanoTime())

    private val _snackbar = MutableStateFlow<SnackbarMessage?>(null)
    val snackbar: StateFlow<SnackbarMessage?> = _snackbar.asStateFlow()

    private val _loggedOut = MutableStateFlow(false)
    val loggedOut: StateFlow<Boolean> = _loggedOut.asStateFlow()

    private var manualLogout = false

    private val _profile = MutableStateFlow(UserProfile())
    val profile: StateFlow<UserProfile> = _profile.asStateFlow()

    private val _isProfileSyncing = MutableStateFlow(true)
    val isProfileSyncing: StateFlow<Boolean> = _isProfileSyncing.asStateFlow()

    private val _isProfileUpdating = MutableStateFlow(false)
    val isProfileUpdating: StateFlow<Boolean> = _isProfileUpdating.asStateFlow()

    init {
        loadCachedSubscriptions()
        loadCachedTickets()
        loadProfile()
        refreshTickets()

        viewModelScope.launch {
            authRepository.authStatus.collect { status ->
                if (status is AuthStatus.NeedsLogin && !manualLogout) {
                    _snackbar.value = SnackbarMessage("Session expired. Please sign in again.")
                    _loggedOut.value = true
                }
            }
        }

        // Validate the stored userId with the new API on startup/foreground.
        viewModelScope.launch { authRepository.checkAuthState() }
    }

    private fun loadCachedSubscriptions() {
        viewModelScope.launch {
            try {
                subscriptionDataStore.getSubscriptions().collect { subs ->
                    _subscriptions.value = subs
                }
            } catch (e: Exception) {
                _snackbar.value = SnackbarMessage(e.message ?: "Failed to load subscriptions")
            }
        }
    }

    private fun loadCachedTickets() {
        viewModelScope.launch {
            try {
                ticketRepository.getCachedTickets().collect { cached ->
                    _tickets.value = cached
                }
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun fetchAndApplyProfile() {
        val userId = tokenDataStore.getUserId() ?: return
        val deviceGuid = tokenDataStore.getDeviceGuid()
        val p = restClient.fetchProfileV2(userId, deviceGuid).getOrThrow()
        _profile.value = UserProfile(
            name = p.firstName ?: p.name,
            surname = p.lastName ?: p.surname,
            email = p.email,
            confirmedEmail = p.confirmedEmail,
            phone = p.cellPhoneNumber ?: p.phone,
            phonePrefix = p.phonePrefix,
            birthDate = p.birthDate,
            imagePath = p.imagePath,
        )
        val profile = _profile.value
        if (accountManager.getActiveAccount()?.id == AccountManager.PENDING_ACCOUNT_ID
            && profile.email.isNotBlank()) {
            accountManager.finalizePendingAccount(profile.email, profile.name, profile.surname)
        }
        profileDataStore.saveProfile(profile)
    }

    private fun loadProfile(showSyncing: Boolean = true) {
        viewModelScope.launch {
            val cached = profileDataStore.getCachedProfile()
            if (cached.name.isNotBlank() || cached.email.isNotBlank()) {
                _profile.value = cached
            }

            if (showSyncing) _isProfileSyncing.value = true
            try {
                fetchAndApplyProfile()
            } catch (e: DuplicateAccountException) {
                _snackbar.value = SnackbarMessage(e.message ?: "Account already exists")
                authRepository.checkAuthState()
                loadCachedSubscriptions()
            } catch (_: Exception) {
            } finally {
                if (showSyncing) _isProfileSyncing.value = false
            }
        }
    }

    fun updateProfile(updated: UserProfile) {
        val previous = _profile.value
        _profile.value = updated
        viewModelScope.launch {
            _isProfileUpdating.value = true
            try {
                val userId = tokenDataStore.getUserId()
                    ?: throw RuntimeException("Not authenticated")
                val deviceUid = tokenDataStore.getDeviceUid()
                restClient.updateAccount(
                    userId, deviceUid,
                    name = updated.name,
                    surname = updated.surname,
                    phone = updated.phone,
                    phonePrefix = updated.phonePrefix,
                    birthDate = updated.birthDate
                ).getOrThrow()
                fetchAndApplyProfile()
                val serverProfile = _profile.value
                if (updated.name != serverProfile.name || updated.surname != serverProfile.surname ||
                    updated.phone != serverProfile.phone) {
                    _snackbar.value = SnackbarMessage("Some changes were not accepted by the server")
                }
            } catch (e: Exception) {
                _profile.value = previous
                _snackbar.value = SnackbarMessage(e.message ?: "Update failed")
            } finally {
                _isProfileUpdating.value = false
            }
        }
    }

    fun refreshProfile() { loadProfile() }

    fun refresh() {
        viewModelScope.launch {
            _isLoading.value = true
            _snackbar.value = null
            try {
                val userId = tokenDataStore.getUserId()
                    ?: throw RuntimeException("Not authenticated")
                val deviceUid = tokenDataStore.getDeviceUid()
                subscriptionRepository.syncSubscriptions(userId, deviceUid).fold(
                    onSuccess = { _subscriptions.value = it },
                    onFailure = { _snackbar.value = SnackbarMessage(it.message ?: "Sync failed") }
                )
            } catch (e: Exception) {
                _snackbar.value = SnackbarMessage(e.message ?: "Sync failed")
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun transferSubscriptions() {
        viewModelScope.launch {
            _isLoading.value = true
            _snackbar.value = null
            try {
                val userId = tokenDataStore.getUserId()
                    ?: throw RuntimeException("Not authenticated")
                val deviceUid = tokenDataStore.getDeviceUid()
                subscriptionRepository.transferSubscriptions(userId, deviceUid).fold(
                    onSuccess = { subs ->
                        _subscriptions.value = subs
                        _snackbar.value = SnackbarMessage(
                            if (subs.isEmpty()) "No subscriptions found" else "Subscriptions synced",
                            isError = false
                        )
                    },
                    onFailure = { e ->
                        _snackbar.value = SnackbarMessage(e.message ?: "Subscription transfer failed")
                    }
                )
            } catch (e: Exception) {
                _snackbar.value = SnackbarMessage(e.message ?: "Subscription transfer failed")
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun refreshTickets() {
        viewModelScope.launch {
            _isTicketsLoading.value = true
            try {
                val userId = tokenDataStore.getUserId() ?: return@launch
                val deviceGuid = tokenDataStore.getDeviceGuid()
                ticketRepository.fetchTickets(userId, deviceGuid)
                    .onFailure { AppLogger.w("REST", "Ticket fetch failed: %s", it.message) }
            } catch (_: Exception) {
            } finally {
                _isTicketsLoading.value = false
            }
        }
    }

    fun exportSession(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isLoading.value = true
            _snackbar.value = null
            try {
                val subs = subscriptionDataStore.getSubscriptions().first()
                val session = SessionJson(
                    version = 2,
                    auth = SessionAuth(
                        userId = tokenDataStore.getUserId(),
                        userName = accountManager.getActiveAccount()?.email,
                        deviceGuid = tokenDataStore.getDeviceGuid()
                    ),
                    deviceUid = try { tokenDataStore.getDeviceUid() } catch (_: Exception) { null },
                    subscriptions = subs.map { s ->
                        SessionSubscription(
                            cardCode = s.cardCode, cardNumber = s.cardNumber, serialNumber = s.serialNumber,
                            holderId = s.holderId, title = s.title, subtitle = s.subtitle, profile = s.profile,
                            name = s.name, startValidity = s.startValidity, endValidity = s.endValidity,
                            carrierCode = s.carrierCode, status = s.status, cachedDataOutBin = s.cachedDataOutBin,
                            vtokenUid = s.vtokenUid, signatureCount = s.signatureCount
                        )
                    },
                    lastSync = subscriptionDataStore.getLastSync()
                )
                val json = session.toJson()
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    ?: throw RuntimeException("Cannot open output stream")
                _snackbar.value = SnackbarMessage("Session exported successfully", isError = false)
            } catch (e: Exception) {
                _snackbar.value = SnackbarMessage(e.message ?: "Export failed")
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun removeAccount(accountId: String) {
        val isActive = accountManager.activeAccountId.value == accountId
        manualLogout = true
        viewModelScope.launch {
            accountManager.removeAccount(accountId)
            if (isActive) {
                val remaining = accountManager.accounts.value
                if (remaining.isEmpty()) {
                    authRepository.invalidate()
                    _subscriptions.value = emptyList()
                    subscriptionDataStore.clearAll()
                    _loggedOut.value = true
                } else {
                    accountManager.switchTo(remaining.first().id)
                    authRepository.checkAuthState()
                    loadCachedSubscriptions()
                    loadProfile()
                }
            }
        }
    }

    fun switchAccount(accountId: String) {
        viewModelScope.launch {
            accountManager.switchTo(accountId)
            authRepository.checkAuthState()
            loadCachedSubscriptions()
            loadProfile()
        }
    }

    var previousAccountId: String? = null
        private set
    private var _addAccountKey = 0

    private val _addAccountReady = MutableStateFlow(false)
    val addAccountReady: StateFlow<Boolean> = _addAccountReady.asStateFlow()

    val addAccountKey: Int get() = _addAccountKey

    fun prepareAddAccount() {
        _addAccountReady.value = false
        previousAccountId = accountManager.activeAccountId.value
        manualLogout = true
        _addAccountKey++
        viewModelScope.launch {
            accountManager.createPendingAccount()
            authRepository.invalidate()
            _addAccountReady.value = true
        }
    }

    fun cancelAddAccount() {
        _addAccountReady.value = false
        manualLogout = false
        viewModelScope.launch {
            accountManager.cancelPendingAccount(previousAccountId)
            authRepository.checkAuthState()
            loadCachedSubscriptions()
            loadProfile()
            refreshTickets()
        }
    }

    fun addNewAccountCompleted() {
        _addAccountReady.value = false
        manualLogout = false
        viewModelScope.launch {
            try {
                fetchAndApplyProfile()
            } catch (_: DuplicateAccountException) {
                _snackbar.value = SnackbarMessage("Account already exists")
            } catch (_: Exception) {}
            loadCachedSubscriptions()
            refresh()
            refreshTickets()
        }
    }

    fun showSnackbar(message: String, isError: Boolean = true) {
        _snackbar.value = SnackbarMessage(message, isError)
    }

    fun clearSnackbar() { _snackbar.value = null }
}
