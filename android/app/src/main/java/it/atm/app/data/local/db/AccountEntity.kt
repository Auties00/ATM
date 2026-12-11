package it.atm.app.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String = "",
    val surname: String = "",
    val email: String = "",
    /** New app.atm.it identity. Replaces the old OIDC access token. */
    val userId: String? = null,
    // Legacy OIDC fields kept so existing databases migrate without data loss.
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val tokenType: String = "Bearer",
    val expiresAt: Long = 0L,
    /** AEP VTS device UID (16 hex chars), used by the SOAP/VTS flow. */
    val deviceUid: String = "",
    val confirmedEmail: Boolean = false,
    val phone: String = "",
    val phonePrefix: String = "",
    val birthDate: String? = null,
    val imagePath: String? = null,
    val onboardingComplete: Boolean = false,
    val lastSync: String? = null,
    val qrSigType: Int = 0,
    val qrInitialKeyId: Int = 0,
    val qrCodeFormat: Int = 1,
    val qrSignatureKeysVTID: Int = 0,
    val activeNfcSubscriptionIndex: Int = -1
) {
    val displayName: String get() = "$name $surname".trim()
    val initials: String get() = buildString {
        if (name.isNotBlank()) append(name.first().uppercase())
        if (surname.isNotBlank()) append(surname.first().uppercase())
    }.ifEmpty { email.firstOrNull()?.uppercase() ?: "?" }
}
