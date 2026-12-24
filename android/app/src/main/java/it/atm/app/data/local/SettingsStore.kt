package it.atm.app.data.local

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** App-wide preferences, shared by every account on this phone. */
@Singleton
class SettingsStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("atm_settings", Context.MODE_PRIVATE)

    private val _openPassOnNfc = MutableStateFlow(prefs.getBoolean(KEY_OPEN_PASS_ON_NFC, false))
    /** Opens passes on the Contactless tab instead of the QR code one. */
    val openPassOnNfc: StateFlow<Boolean> = _openPassOnNfc.asStateFlow()

    fun setOpenPassOnNfc(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_OPEN_PASS_ON_NFC, enabled) }
        _openPassOnNfc.value = enabled
    }

    private companion object {
        const val KEY_OPEN_PASS_ON_NFC = "open_pass_on_nfc"
    }
}
