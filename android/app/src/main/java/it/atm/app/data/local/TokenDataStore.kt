package it.atm.app.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import it.atm.app.auth.AccountManager
import it.atm.app.util.AppLogger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TokenDataStore @Inject constructor(
    @ApplicationContext context: Context,
    private val accountManager: AccountManager
) {
    private val prefs = context.getSharedPreferences("atm_device", Context.MODE_PRIVATE)
    private var onboardingCompleteOverride: Boolean? = null

    // ---------------------------------------------------------------- session

    /** The app.atm.it user id. This is the whole "session" in the new API. */
    fun getUserId(): String? = accountManager.getActiveAccount()?.userId

    suspend fun saveUserId(userId: String) {
        AppLogger.d("DATA", "Saving userId")
        accountManager.updateActiveAccount { it.copy(userId = userId) }
    }

    /**
     * Install-level device GUID, sent as `datadog-device-guid` and used as
     * `deviceGuid` by the new REST services. Generated once per install.
     */
    fun getDeviceGuid(): String {
        val existing = prefs.getString(KEY_DEVICE_GUID, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString().uppercase()
        prefs.edit().putString(KEY_DEVICE_GUID, generated).apply()
        return generated
    }

    fun saveDeviceGuid(guid: String) {
        if (guid.isNotBlank()) prefs.edit().putString(KEY_DEVICE_GUID, guid).apply()
    }

    // --------------------------------------------------------- onboarding flag

    suspend fun setOnboardingComplete() {
        onboardingCompleteOverride = true
        accountManager.updateActiveAccount { it.copy(onboardingComplete = true) }
    }

    fun isOnboardingComplete(): Boolean {
        return onboardingCompleteOverride
            ?: (accountManager.getActiveAccount()?.onboardingComplete ?: false)
    }

    // ------------------------------------------------------ AEP/VTS device UID

    private val deviceUidMutex = Mutex()

    /** 16 hex chars, used by the AEP VTS SOAP protocol. */
    suspend fun getDeviceUid(): String = deviceUidMutex.withLock {
        val account = accountManager.getActiveAccount()
        val existing = account?.deviceUid?.takeIf { it.isNotBlank() }
        if (existing != null) return@withLock existing
        val generated = UUID.randomUUID().toString().replace("-", "").substring(0, 16)
        if (account != null) {
            accountManager.updateActiveAccount { it.copy(deviceUid = generated) }
        }
        generated
    }

    suspend fun saveDeviceUid(uid: String) {
        accountManager.updateActiveAccount { it.copy(deviceUid = uid) }
    }

    // --------------------------------------------------------------- teardown

    suspend fun clearAll() {
        AppLogger.d("DATA", "Clearing session")
        val activeId = accountManager.activeAccountId.value
        if (activeId != null) {
            accountManager.removeAccount(activeId)
        }
        onboardingCompleteOverride = null
    }

    private companion object {
        const val KEY_DEVICE_GUID = "device_guid"
    }
}
