package it.atm.app.ui.qrcode

import java.time.LocalDate

enum class PassTab { QR_CODE, CONTACTLESS }

data class PassInfo(
    val title: String,
    val holder: String,
    val cardNumber: String,
    val startDate: LocalDate?,
    val endDate: LocalDate?,
    val photoUrl: String? = null
)

enum class PassValidity { VALID, NOT_STARTED, EXPIRED, UNKNOWN }

fun PassInfo.validityOn(today: LocalDate): PassValidity = when {
    endDate == null -> PassValidity.UNKNOWN
    today.isAfter(endDate) -> PassValidity.EXPIRED
    startDate != null && today.isBefore(startDate) -> PassValidity.NOT_STARTED
    else -> PassValidity.VALID
}

/** Accepts both plain ISO dates and ISO date-times, which the backends mix. */
fun parsePassDate(value: String): LocalDate? =
    runCatching { LocalDate.parse(value.take(10)) }.getOrNull()

enum class ContactlessStatus { PREPARING, READY, NFC_OFF, NOT_ACTIVATED, UNSUPPORTED }

/**
 * NFC being switched on is not enough: the HCE service only answers for the subscription
 * marked active, so [isServingPass] has to hold too before the pass is shown as ready.
 */
fun contactlessStatus(
    isSupported: Boolean,
    isNfcEnabled: Boolean,
    isServingPass: Boolean,
    isPreparing: Boolean
): ContactlessStatus = when {
    !isSupported -> ContactlessStatus.UNSUPPORTED
    !isNfcEnabled -> ContactlessStatus.NFC_OFF
    isServingPass -> ContactlessStatus.READY
    isPreparing -> ContactlessStatus.PREPARING
    else -> ContactlessStatus.NOT_ACTIVATED
}
