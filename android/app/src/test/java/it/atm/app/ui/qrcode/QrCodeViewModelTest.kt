package it.atm.app.ui.qrcode

import io.mockk.every
import io.mockk.mockk
import it.atm.app.data.local.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Test

class QrCodeViewModelTest {
    @Test
    fun `default tab follows the setting after the view model was created`() {
        val openPassOnNfc = MutableStateFlow(false)
        val settings = mockk<SettingsStore> { every { this@mockk.openPassOnNfc } returns openPassOnNfc }
        val viewModel = QrCodeViewModel(mockk(), mockk(), mockk(), mockk(), settings, mockk())

        assertEquals(PassTab.QR_CODE, viewModel.defaultTab)
        openPassOnNfc.value = true
        assertEquals(PassTab.CONTACTLESS, viewModel.defaultTab)
    }
}
