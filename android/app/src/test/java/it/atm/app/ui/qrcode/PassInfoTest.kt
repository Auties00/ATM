package it.atm.app.ui.qrcode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PassInfoTest {
    private val start = LocalDate.of(2026, 10, 1)
    private val end = LocalDate.of(2027, 9, 30)
    private val pass = PassInfo("Annuale", "Mario Rossi", "1", start, end)

    @Test
    fun `validity includes both boundary days`() {
        assertEquals(PassValidity.NOT_STARTED, pass.validityOn(start.minusDays(1)))
        assertEquals(PassValidity.VALID, pass.validityOn(start))
        assertEquals(PassValidity.VALID, pass.validityOn(end))
        assertEquals(PassValidity.EXPIRED, pass.validityOn(end.plusDays(1)))
    }

    @Test
    fun `validity is not claimed without an end date`() {
        assertEquals(PassValidity.UNKNOWN, pass.copy(endDate = null).validityOn(start))
    }

    @Test
    fun `parses dates and date-times, rejects garbage`() {
        assertEquals(start, parsePassDate("2026-10-01"))
        assertEquals(start, parsePassDate("2026-10-01T00:00:00"))
        assertNull(parsePassDate(""))
        assertNull(parsePassDate("01/10/2026"))
    }

    @Test
    fun `ready requires nfc on and this pass being served`() {
        fun status(nfc: Boolean, serving: Boolean, preparing: Boolean) =
            contactlessStatus(true, nfc, serving, preparing)
        assertEquals(ContactlessStatus.READY, status(nfc = true, serving = true, preparing = true))
        assertEquals(ContactlessStatus.NFC_OFF, status(nfc = false, serving = true, preparing = false))
        assertEquals(ContactlessStatus.PREPARING, status(nfc = true, serving = false, preparing = true))
        assertEquals(ContactlessStatus.NOT_ACTIVATED, status(nfc = true, serving = false, preparing = false))
    }
}
