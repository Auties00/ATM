package it.atm.app.data.repository

import it.atm.app.data.local.TicketDataStore
import it.atm.app.data.remote.rest.AtmRestClient
import it.atm.app.data.remote.rest.Ticket
import it.atm.app.data.remote.rest.TicketQrCodeResponse
import it.atm.app.data.remote.rest.TicketValidateCoordinates
import it.atm.app.domain.repository.TicketRepository
import it.atm.app.auth.AccountManager

import it.atm.app.util.AppLogger
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TicketRepositoryImpl @Inject constructor(
    private val restClient: AtmRestClient,
    private val ticketDataStore: TicketDataStore,
    private val accountManager: AccountManager
) : TicketRepository {

    override suspend fun fetchTickets(userId: String, deviceGuid: String): Result<List<Ticket>> =
        coroutineScope {
            AppLogger.d("REST", "Fetching tickets (new API)")
            // Pin the account before the network calls: the user can switch accounts
            // while they are in flight, and the fetched tickets belong to this account.
            val accountId = accountManager.activeAccountId.value
            val primary = async { restClient.loadTicketsV2(userId, deviceGuid) }
            val secondary = async { restClient.fetchTicketsByUser(deviceGuid) }
            val primaryResult = primary.await()
            val secondaryResult = secondary.await()

            // loadTickets is authoritative; getTicketsByUser is a best-effort extra
            // source on another service. Never replace the cache when the primary
            // source failed, but do not let an auxiliary outage block a good result.
            if (primaryResult.isFailure) {
                val error = primaryResult.exceptionOrNull()
                    ?: secondaryResult.exceptionOrNull()
                    ?: RuntimeException("Failed to load tickets")
                return@coroutineScope Result.failure(error)
            }

            val tickets = buildList {
                primaryResult.getOrNull()?.let(::addAll)
                secondaryResult.getOrNull()?.let(::addAll)
            }.distinctBy { it.ticketId.ifBlank { it.ticketNumber } }

            if (accountId != null) {
                ticketDataStore.saveTickets(accountId, tickets)
            }
            Result.success(tickets)
        }

    override fun getCachedTickets(): Flow<List<Ticket>> {
        return ticketDataStore.getTickets()
    }

    override suspend fun fetchTicketQrCode(ticket: Ticket): Result<TicketQrCodeResponse> {
        val asset = ticket.qrCodeAsset?.takeIf { it.isNotBlank() }
        if (asset != null) {
            // Accept raw base64 images as well as data URIs; strip the data-URI
            // prefix so TicketQrViewModel can Base64-decode the payload.
            val payload = asset.substringAfter(',', asset)
            val isImage = asset.startsWith("data:image", ignoreCase = true) ||
                looksLikeBase64Image(payload)
            return Result.success(
                TicketQrCodeResponse(
                    ticketId = ticket.ticketId,
                    qrCodeType = if (isImage) "QRCODE_BASE64_IMG" else "QRCODE",
                    qrCodeValue = if (isImage) payload else asset
                )
            )
        }
        val code = ticket.qrCode?.takeIf { it.isNotBlank() }
            ?: return Result.failure(RuntimeException("This ticket has no QR code"))
        return Result.success(
            TicketQrCodeResponse(
                ticketId = ticket.ticketId,
                qrCodeType = "QRCODE",
                qrCodeValue = code
            )
        )
    }

    private fun looksLikeBase64Image(value: String): Boolean =
        value.startsWith("/9j/") || value.startsWith("iVBOR") ||
            value.startsWith("R0lGOD") || value.startsWith("UklGR")

    override suspend fun validateTicket(
        userId: String,
        deviceGuid: String,
        ticketId: String,
        coordinates: TicketValidateCoordinates?,
        runsNr: Int?,
        integratedProgressive: Int?,
        qrCodeValidationValue: String?,
        textValidationValue: String?,
        beaconValidationValue: String?
    ): Result<Unit> {
        return restClient.validateTicketV2(
            userId = userId,
            deviceGuid = deviceGuid,
            ticketId = ticketId,
            coordinates = coordinates,
            runsNr = runsNr,
            integratedProgressive = integratedProgressive,
            qrCodeValidationValue = qrCodeValidationValue,
            textValidationValue = textValidationValue,
            beaconValidationValue = beaconValidationValue
        )
    }
}
