package it.atm.app.domain.repository

import it.atm.app.data.remote.rest.Ticket
import it.atm.app.data.remote.rest.TicketQrCodeResponse
import it.atm.app.data.remote.rest.TicketValidateCoordinates
import kotlinx.coroutines.flow.Flow


interface TicketRepository {
    suspend fun fetchTickets(userId: String, deviceGuid: String): Result<List<Ticket>>
    fun getCachedTickets(): Flow<List<Ticket>>

    /** New API returns the QR payload inside the ticket, so no extra call is needed. */
    suspend fun fetchTicketQrCode(ticket: Ticket): Result<TicketQrCodeResponse>

    suspend fun validateTicket(
        userId: String,
        deviceGuid: String,
        ticketId: String,
        coordinates: TicketValidateCoordinates? = null,
        runsNr: Int? = null,
        integratedProgressive: Int? = null,
        qrCodeValidationValue: String? = null,
        textValidationValue: String? = null,
        beaconValidationValue: String? = null
    ): Result<Unit>
}
