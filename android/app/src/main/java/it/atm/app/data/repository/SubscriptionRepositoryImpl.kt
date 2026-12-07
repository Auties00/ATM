package it.atm.app.data.repository

import it.atm.app.data.local.SubscriptionDataStore
import it.atm.app.data.local.db.SubscriptionEntity
import it.atm.app.data.remote.vts.SoapXmlParser
import it.atm.app.data.remote.vts.VtsSoapClient
import it.atm.app.domain.model.QrConfig
import it.atm.app.domain.model.VToken
import it.atm.app.domain.repository.SubscriptionRepository
import it.atm.app.auth.AccountManager

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import it.atm.app.util.AppLogger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Subscriptions are now sourced entirely from the AEP VTS wallet: the new
 * app.atm.it REST endpoints expose passes only through the VTS/Soap flow.
 *
 * The VToken contract data (GetInfoCard) carries the pass description and
 * validity dates, so the retired be.atm.it card endpoints are no longer used.
 */
@Singleton
class SubscriptionRepositoryImpl @Inject constructor(
    private val vtsSoapClient: VtsSoapClient,
    private val subscriptionDataStore: SubscriptionDataStore,
    private val accountManager: AccountManager
) : SubscriptionRepository {

    companion object {
        private const val CARRIER_CODE = "0723"
    }

    /**
     * Claims any VTokens parked on other devices of the same account (for
     * example the official app) and binds them to our AEP device. This is the
     * same transfer the old app performed.
     */
    override suspend fun transferSubscriptions(
        userId: String,
        deviceUid: String
    ): Result<List<SubscriptionEntity>> {
        AppLogger.d("SYNC", "Starting VToken transfer flow")
        return try {
            val email = accountManager.getActiveAccount()?.email.orEmpty()
            val sessionId = vtsSoapClient.initSession(deviceUid)
            try {
                vtsSoapClient.setClientInfo(sessionId)
                vtsSoapClient.getServerInfo(sessionId)

                if (email.isNotBlank()) {
                    val clientInfoXml = vtsSoapClient.getClientInfo(sessionId, email)
                    val userIds = SoapXmlParser.parseUserIds(clientInfoXml)
                    AppLogger.d("SYNC", "VTS userIds=%s", userIds)
                    val targetUserId = userIds.lastOrNull()
                    if (targetUserId != null) {
                        vtsSoapClient.assignDeviceToUser(sessionId, targetUserId, deviceUid)

                        val devicesXml = vtsSoapClient.getDevices(sessionId, email)
                        val devices = SoapXmlParser.parseDeviceUids(devicesXml)
                        AppLogger.d("SYNC", "VTS devices=%s", devices)
                        for (sourceDevice in devices) {
                            if (sourceDevice == deviceUid) continue
                            try {
                                vtsSoapClient.moveVTokens(sessionId, sourceDevice, deviceUid)
                                AppLogger.d("SYNC", "Moved VTokens %s -> %s", sourceDevice, deviceUid)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                AppLogger.w("SYNC", "MoveVTokens from %s failed: %s", sourceDevice, e.message)
                            }
                        }
                    }
                }
            } finally {
                vtsSoapClient.closeSession(sessionId)
            }
            syncSubscriptions(userId, deviceUid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e("SYNC", "Transfer failed: %s", e.message)
            Result.failure(e)
        }
    }

    override suspend fun syncSubscriptions(
        userId: String,
        deviceUid: String
    ): Result<List<SubscriptionEntity>> = coroutineScope {
        AppLogger.d("SYNC", "Syncing subscriptions from VTS")
        try {
            val accountId = accountManager.activeAccountId.value
                ?: throw RuntimeException("No active account")
            val account = accountManager.getActiveAccount()
            val sessionId = vtsSoapClient.initSession(deviceUid)
            var qrConfig = QrConfig()
            val subscriptions = mutableListOf<SubscriptionEntity>()
            try {
                vtsSoapClient.setClientInfo(sessionId)
                qrConfig = try {
                    vtsSoapClient.getServerInfo(sessionId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    QrConfig()
                }
                try {
                    vtsSoapClient.getClientInfo(sessionId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }

                val vtokens = vtsSoapClient.getVTokenList(sessionId, deviceUid)
                AppLogger.d("SYNC", "VTS tokens: %s", vtokens.map { it.uid })
                val seenContracts = mutableSetOf<String>()

                for (vtoken in vtokens.sortedByDescending { it.signatureCount }) {
                    // Cheap probe first: the pass payload is ~1 KB; the wallet also
                    // contains large image/receipt objects we must not regenerate.
                    val probe = try {
                        vtsSoapClient.getVToken(sessionId, vtoken.uid)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    } ?: continue
                    if (probe.length > 20_000) continue

                    val contract = try {
                        vtsSoapClient.getInfoCard(sessionId, probe)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }

                    val description = contract?.contractDescription
                    if (description.isNullOrBlank()) continue

                    val start = contract.contractStartValidity.orEmpty()
                    val end = contract.contractEndValidity.orEmpty()
                    val contractKey = "$description|$start|$end"
                    if (!seenContracts.add(contractKey)) continue

                    val signatureCount = vtoken.signatureCount.coerceAtLeast(1)
                    try {
                        vtsSoapClient.generateVToken(sessionId, vtoken.uid, signatureCount)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                    val dataOutBin = try {
                        vtsSoapClient.getVToken(sessionId, vtoken.uid)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    } ?: probe

                    subscriptions += SubscriptionEntity(
                        accountId = accountId,
                        cardCode = "VTS-${vtoken.uid}",
                        cardNumber = "Digital pass",
                        serialNumber = "",
                        holderId = "",
                        title = description,
                        subtitle = "Digital pass",
                        profile = "",
                        name = account?.displayName.orEmpty(),
                        startValidity = start.take(10),
                        endValidity = end.take(10),
                        carrierCode = CARRIER_CODE,
                        status = 0,
                        cachedDataOutBin = dataOutBin,
                        vtokenUid = vtoken.uid,
                        signatureCount = signatureCount
                    )
                }
            } finally {
                vtsSoapClient.closeSession(sessionId)
            }

            // An empty VTS result is normally an error (RetCode failure, missing or
            // malformed DataOutXml), not a wiped wallet; never replace cached passes
            // with nothing.
            if (subscriptions.isEmpty() &&
                subscriptionDataStore.getSubscriptionsForAccount(accountId).isNotEmpty()
            ) {
                throw RuntimeException("VTS returned no passes; keeping the cached subscriptions")
            }
            if (accountManager.activeAccountId.value != accountId) {
                throw RuntimeException("Account changed during sync; result discarded")
            }
            subscriptionDataStore.saveSubscriptions(accountId, subscriptions)
            subscriptionDataStore.saveQrConfig(qrConfig)
            AppLogger.d("SYNC", "Sync complete: %d subscriptions", subscriptions.size)
            Result.success(subscriptions.toList())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e("SYNC", "Sync failed: %s", e.message)
            Result.failure(e)
        }
    }

    override fun getCachedSubscriptions(): Flow<List<SubscriptionEntity>> {
        return subscriptionDataStore.getSubscriptions()
    }
}
