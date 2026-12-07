package it.atm.app.data.remote.rest

import it.atm.app.auth.AuthConstants

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import it.atm.app.util.AppLogger
import java.util.concurrent.TimeUnit
import javax.inject.Inject

class AtmRestClient @Inject constructor(
    private val httpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }
    private val jsonMediaType = "application/json".toMediaType()
    private val baseUrl = AuthConstants.BASE_URL

    // ================================================================ new API

    private fun newApiHeaders(userId: String?, deviceGuid: String): Map<String, String> = buildMap {
        put("Accept", "application/json")
        put("User-Agent", AuthConstants.USER_AGENT)
        put("ocp-apim-subscription-key", AuthConstants.APIM_KEY)
        put("datadog-device-guid", deviceGuid)
        if (!userId.isNullOrBlank()) put("datadog-userid", userId)
    }

    private fun Request.Builder.applyHeaders(headers: Map<String, String>): Request.Builder {
        headers.forEach { (key, value) -> addHeader(key, value) }
        return this
    }

    suspend fun signIn(
        userName: String,
        password: String,
        deviceGuid: String
    ): Result<SignInResponse> = withContext(Dispatchers.IO) {
        AppLogger.d("REST", "signIn user=%s", userName)
        try {
            val body = json.encodeToString(SignInRequest.serializer(), SignInRequest(userName, password))
            val request = Request.Builder()
                .url("$baseUrl${AuthConstants.SIGNIN_PATH}?lang=en")
                .post(body.toRequestBody(jsonMediaType))
                .applyHeaders(newApiHeaders(null, deviceGuid) + mapOf("Content-Type" to "application/json"))
                .build()
            httpClient.newCall(request).execute().use { resp ->
                val responseBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        RuntimeException("Signin failed: HTTP ${resp.code} ${responseBody.take(200)}")
                    )
                }
                val envelope = json.decodeFromString<SignInEnvelope>(responseBody)
                if (envelope.status?.status == false) {
                    return@withContext Result.failure(
                        RuntimeException(envelope.status.message ?: envelope.status.description ?: "Signin failed")
                    )
                }
                val payload = envelope.response
                    ?: return@withContext Result.failure(RuntimeException("Signin: empty response"))
                Result.success(payload)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun isValid(
        userName: String,
        userId: String,
        deviceGuid: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        AppLogger.d("REST", "isValid")
        try {
            val body = json.encodeToString(IsValidRequest.serializer(), IsValidRequest(userName, userId))
            val request = Request.Builder()
                .url("$baseUrl${AuthConstants.IS_VALID_PATH}?lang=en")
                .post(body.toRequestBody(jsonMediaType))
                .applyHeaders(newApiHeaders(userId, deviceGuid) + mapOf("Content-Type" to "application/json"))
                .build()
            httpClient.newCall(request).execute().use { resp ->
                val responseBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("isValid failed: HTTP ${resp.code}"))
                }
                val envelope = json.decodeFromString<ApiEnvelope<String>>(responseBody)
                if (envelope.status?.status == false) {
                    return@withContext Result.failure(
                        RuntimeException(envelope.status.message ?: "Account is not valid")
                    )
                }
                Result.success(envelope.response == "0")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchProfileV2(
        userId: String,
        deviceGuid: String
    ): Result<AccountProfileResponse> = withContext(Dispatchers.IO) {
        AppLogger.d("REST", "getProfileData")
        try {
            val body = json.encodeToString(UserIdRequest.serializer(), UserIdRequest(userId))
            val request = Request.Builder()
                .url("$baseUrl${AuthConstants.PROFILE_PATH}?lang=en")
                .post(body.toRequestBody(jsonMediaType))
                .applyHeaders(newApiHeaders(userId, deviceGuid) + mapOf("Content-Type" to "application/json"))
                .build()
            httpClient.newCall(request).execute().use { resp ->
                val responseBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("getProfile failed: HTTP ${resp.code}"))
                }
                val envelope = json.decodeFromString<ApiEnvelope<AccountProfileResponse>>(responseBody)
                if (envelope.status?.status == false) {
                    return@withContext Result.failure(
                        RuntimeException(envelope.status.message ?: "Profile request failed")
                    )
                }
                envelope.response?.let { Result.success(it) }
                    ?: Result.failure(RuntimeException("Profile response is empty"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loadTicketsV2(
        userId: String,
        deviceGuid: String,
        language: String = "en"
    ): Result<List<Ticket>> = withContext(Dispatchers.IO) {
        AppLogger.d("REST", "loadTickets")
        try {
            val body = json.encodeToString(
                LoadTicketsRequest.serializer(),
                LoadTicketsRequest(language, userId, deviceGuid)
            )
            val request = Request.Builder()
                .url("$baseUrl${AuthConstants.LOAD_TICKETS_PATH}?lang=$language")
                .post(body.toRequestBody(jsonMediaType))
                .applyHeaders(newApiHeaders(userId, deviceGuid) + mapOf("Content-Type" to "application/json"))
                .build()
            httpClient.newCall(request).execute().use { resp ->
                val responseBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("loadTickets failed: HTTP ${resp.code}"))
                }
                val tickets = parseTicketsFromEnvelope(responseBody)
                    ?: return@withContext Result.failure(
                        RuntimeException("loadTickets: invalid or error response")
                    )
                Result.success(tickets)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchTicketsByUser(
        deviceGuid: String,
        language: String = "en"
    ): Result<List<Ticket>> = withContext(Dispatchers.IO) {
        AppLogger.d("REST", "getTicketsByUser")
        try {
            val request = Request.Builder()
                .url("$baseUrl${AuthConstants.TICKETS_BY_USER_PATH}?uuid=$deviceGuid&lang=$language")
                .get()
                .applyHeaders(newApiHeaders(null, deviceGuid))
                .build()
            httpClient.newCall(request).execute().use { resp ->
                val responseBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("getTicketsByUser failed: HTTP ${resp.code}"))
                }
                val tickets = parseTicketsFromEnvelope(responseBody)
                    ?: return@withContext Result.failure(
                        RuntimeException("getTicketsByUser: invalid or error response")
                    )
                Result.success(tickets)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun validateTicketV2(
        userId: String,
        deviceGuid: String,
        ticketId: String,
        coordinates: TicketValidateCoordinates? = null,
        runsNr: Int? = null,
        integratedProgressive: Int? = null,
        qrCodeValidationValue: String? = null,
        textValidationValue: String? = null,
        beaconValidationValue: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        AppLogger.d("REST", "validateTicket ticketId=%s", ticketId)
        try {
            val payload = TicketValidateV2Request(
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
            val body = json.encodeToString(TicketValidateV2Request.serializer(), payload)
            val request = Request.Builder()
                .url("$baseUrl${AuthConstants.VALIDATE_TICKET_PATH}?lang=en")
                .post(body.toRequestBody(jsonMediaType))
                .applyHeaders(newApiHeaders(userId, deviceGuid) + mapOf("Content-Type" to "application/json"))
                .build()
            httpClient.newCall(request).execute().use { resp ->
                val responseBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        RuntimeException("Ticket validation failed: HTTP ${resp.code} ${responseBody.take(300)}")
                    )
                }
                val root = runCatching {
                    json.parseToJsonElement(responseBody) as? JsonObject
                }.getOrNull() ?: return@withContext Result.failure(
                    RuntimeException("Ticket validation failed: invalid server response")
                )
                val status = root["status"] as? JsonObject
                val ok = status?.get("status")?.jsonPrimitive?.booleanOrNull ?: true
                if (!ok) {
                    val message = (status?.get("description") ?: status?.get("message"))
                        ?.jsonPrimitive?.contentOrNull
                    return@withContext Result.failure(RuntimeException(message ?: "Ticket validation failed"))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ------------------------------------------------------------ ticket parsing

    /**
     * Returns null when the envelope reports a failure or cannot be parsed, so
     * callers surface an error instead of treating it as an empty ticket list
     * (which would wipe the cached tickets).
     */
    private fun parseTicketsFromEnvelope(body: String): List<Ticket>? {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: return null
        val statusEl = root["status"] as? JsonObject
        if (statusEl != null) {
            val ok = statusEl["status"]?.jsonPrimitive?.booleanOrNull ?: true
            if (!ok) return null
        }
        val response = root["response"] ?: return null
        return parseTicketsElement(response)
    }

    private fun parseTicketsElement(element: JsonElement): List<Ticket> {
        val result = mutableListOf<Ticket>()

        fun add(obj: JsonObject, inheritedStatus: String?) {
            result += toTicket(obj, inheritedStatus)
        }

        when (element) {
            is JsonArray -> element.forEach { if (it is JsonObject) add(it, null) }
            is JsonObject -> {
                when (val ticketsByStatus = element["ticketsByStatus"]) {
                    is JsonArray -> ticketsByStatus.forEach { group ->
                        if (group is JsonObject) {
                            val status = group.str("status")
                                ?: group.str("statusType")
                                ?: group.str("type")
                            val tickets = group.arr("tickets")
                                ?: group.arr("ticketModels")
                                ?: group.arr("ticketList")
                                ?: group.arr("list")
                            if (tickets != null) {
                                tickets.forEach { if (it is JsonObject) add(it, status) }
                            } else if (group["ticketId"] != null) {
                                add(group, status)
                            }
                        }
                    }
                    is JsonObject -> ticketsByStatus.entries.forEach { (status, value) ->
                        if (value is JsonArray) {
                            value.forEach { if (it is JsonObject) add(it, status) }
                        }
                    }
                    else -> {
                        val tickets = element.arr("tickets") ?: element.arr("items")
                        if (tickets != null) {
                            tickets.forEach { if (it is JsonObject) add(it, null) }
                        } else if (element["ticketId"] != null) {
                            add(element, null)
                        }
                    }
                }
            }
            else -> Unit
        }
        return result.distinctBy { it.ticketId.ifBlank { it.ticketNumber } }
    }

    private fun toTicket(obj: JsonObject, inheritedStatus: String?): Ticket {
        val status = obj.str("status") ?: obj.str("statusType") ?: inheritedStatus.orEmpty()
        val centsPrice = obj["centsPrice"]?.jsonPrimitive?.longOrNull
        val amount = when {
            centsPrice != null -> centsPrice / 100.0
            obj["amount"]?.jsonPrimitive?.doubleOrNull != null ->
                obj["amount"]!!.jsonPrimitive.doubleOrNull ?: 0.0
            obj["price"]?.jsonPrimitive?.doubleOrNull != null ->
                obj["price"]!!.jsonPrimitive.doubleOrNull ?: 0.0
            else -> 0.0
        }
        val qrCode = obj.str("qrCode")
        val qrCodeAsset = obj.str("qrCodeAsset")
        val validations = (obj["validations"] as? JsonArray)?.mapNotNull { entry ->
            (entry as? JsonObject)?.let { v ->
                TicketValidation(
                    validationId = v.str("validationId"),
                    validityStart = v.str("validityStart"),
                    validityEnd = v.str("validityEnd"),
                    isActive = v["isActive"]?.jsonPrimitive?.booleanOrNull,
                    line = v.str("line"),
                    direction = v.str("direction")
                )
            }
        }
        val qrSettings = (obj["qrCodeSettings"] as? JsonObject)?.let { s ->
            TicketQrCodeSettings(
                generationMode = s.str("generationMode"),
                hasAutoRefresh = s["hasAutoRefresh"]?.jsonPrimitive?.booleanOrNull ?: false,
                refreshInterval = s["refreshInterval"]?.jsonPrimitive?.longOrNull
            )
        } ?: if (!qrCode.isNullOrBlank() || !qrCodeAsset.isNullOrBlank()) {
            TicketQrCodeSettings(
                generationMode = if (!qrCodeAsset.isNullOrBlank()) "QRCODE_ASSET" else "QRCODE_EMBEDDED",
                hasAutoRefresh = false
            )
        } else {
            null
        }
        return Ticket(
            ticketId = obj.str("ticketId") ?: obj.str("id") ?: "",
            ticketNumber = obj.str("ticketNumber") ?: "",
            description = obj.str("ticketName")
                ?: obj.str("description")
                ?: obj.str("ticketInfo")
                ?: "Ticket",
            route = obj.str("carrierName") ?: obj.str("route"),
            purchaseDateTime = obj.str("issueDate") ?: obj.str("purchaseDateTime"),
            amount = amount,
            showAmount = amount > 0,
            status = status,
            validity = obj.str("validity"),
            qrCodeSettings = qrSettings,
            validations = validations,
            startDatetime = obj.str("validityStartDate"),
            expiredDatetime = obj.str("validityEndDate"),
            tripsNumber = obj["remainingRuns"]?.jsonPrimitive?.intOrNull
                ?: obj["tripsNumber"]?.jsonPrimitive?.intOrNull
                ?: 0,
            hasNFCValidationAllowed = obj["hasNFCValidationAllowed"]?.jsonPrimitive?.booleanOrNull ?: false,
            ticketPnr = obj.str("ticketPnr"),
            qrCode = qrCode,
            qrCodeAsset = qrCodeAsset,
            validityStartDate = obj.str("validityStartDate"),
            validityEndDate = obj.str("validityEndDate"),
            remainingRuns = obj["remainingRuns"]?.jsonPrimitive?.intOrNull
        )
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

    // ============================================================ legacy API
    // Kept for the not-yet-migrated subscription/VTS flows.

    private fun buildBaseHeaders(
        token: String,
        deviceUid: String
    ): Map<String, String> = mapOf(
        "Authorization" to "Bearer $token",
        "client" to "${AuthConstants.CLIENT_ID};${AuthConstants.APP_VERSION}",
        "deviceid" to deviceUid,
        "appbuild" to AuthConstants.APP_BUILD,
        "culture" to "en-GB",
        "Content-Type" to "application/json",
        "Accept" to "application/json",
        "User-Agent" to "okhttp/4.4.0"
    )

    private fun buildTicketingHeaders(
        token: String,
        deviceUid: String
    ): Map<String, String> = buildBaseHeaders(token, deviceUid) + mapOf(
        "AepVtsSdk" to AuthConstants.SDK_VERSION,
        "DeviceUniqueIdAep" to deviceUid
    )

    suspend fun syncAccount(token: String, deviceUid: String): Result<Unit> = withContext(Dispatchers.IO) {
        AppLogger.d("REST","syncAccount")
        try {
            val request = Request.Builder()
                .url("${AuthConstants.LEGACY_BASE}/app.gateway/api/userservice/v1/Account/Sync")
                .get()
                .applyHeaders(buildBaseHeaders(token, deviceUid))
                .build()
            val response = httpClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("syncAccount failed: HTTP ${resp.code}"))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchChecks(token: String, deviceUid: String): Result<ChecksResponse> = withContext(Dispatchers.IO) {
        AppLogger.d("REST","fetchChecks")
        try {
            val request = Request.Builder()
                .url("${AuthConstants.TICKETING_BASE}/Checks")
                .get()
                .applyHeaders(buildTicketingHeaders(token, deviceUid))
                .build()
            val response = httpClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("fetchChecks failed: HTTP ${resp.code}"))
                }
                val body = resp.body?.string() ?: return@withContext Result.failure(RuntimeException("fetchChecks: empty body"))
                Result.success(json.decodeFromString<ChecksResponse>(body))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchUserCards(token: String, deviceUid: String, carrierCode: String): Result<List<CardItem>> = withContext(Dispatchers.IO) {
        AppLogger.d("REST","fetchUserCards carrier=%s", carrierCode)
        try {
            val requestBody = json.encodeToString(
                JsonObject.serializer(),
                buildJsonObject {
                    put("CarrierCode", JsonPrimitive(carrierCode))
                    put("RequestExternalTicketCardData", JsonPrimitive(true))
                }
            )
            val request = Request.Builder()
                .url("${AuthConstants.LEGACY_BASE}/app.gateway/api/transport.passes/GetUserCardsV2")
                .post(requestBody.toRequestBody(jsonMediaType))
                .applyHeaders(buildTicketingHeaders(token, deviceUid))
                .build()
            val response = httpClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("fetchUserCards failed: HTTP ${resp.code}"))
                }
                val body = resp.body?.string() ?: return@withContext Result.failure(RuntimeException("fetchUserCards: empty body"))
                val parsed = json.decodeFromString<UserCardsResponse>(body)
                val cards = mutableListOf<CardItem>()
                parsed.userCards?.forEach { userCard ->
                    userCard.cardsItems?.let { cards.addAll(it) }
                }
                Result.success(cards.toList())
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun initiateMigration(token: String, deviceUid: String): Result<Unit> = withContext(Dispatchers.IO) {
        AppLogger.d("REST","initiateMigration")
        try {
            val request = Request.Builder()
                .url("${AuthConstants.TICKETING_BASE}/Tickets/Migration")
                .post("{}".toRequestBody(jsonMediaType))
                .applyHeaders(buildTicketingHeaders(token, deviceUid))
                .build()
            val migrationClient = httpClient.newBuilder().readTimeout(30, TimeUnit.SECONDS).build()
            val response = migrationClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty().trim()
                    return@withContext Result.failure(RuntimeException("Migration failed: HTTP ${resp.code} $body"))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun executeAepMigration(token: String, deviceUid: String, carrierCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        AppLogger.d("REST","executeAepMigration carrier=%s", carrierCode)
        try {
            val request = Request.Builder()
                .url("${AuthConstants.TICKETING_BASE}/Migration/ExecuteAepMigrations/$carrierCode")
                .get()
                .applyHeaders(buildTicketingHeaders(token, deviceUid))
                .build()
            val migrationClient = httpClient.newBuilder().readTimeout(30, TimeUnit.SECONDS).build()
            val response = migrationClient.newCall(request).execute()
            response.use { resp ->
                val body = resp.body?.string().orEmpty().trim()
                if (body.isNotEmpty()) {
                    try {
                        val data = json.decodeFromString<MigrationResponse>(body)
                        if (data.success == false) {
                            val errorCode = data.errorCode ?: ""
                            val message = AuthConstants.MIGRATION_ERRORS[errorCode]
                                ?: data.errorMessage
                                ?: data.message
                                ?: "Unknown error ($errorCode)"
                            return@withContext Result.failure(RuntimeException(message))
                        }
                    } catch (_: Exception) {}
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("Unknown error"))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchTickets(token: String, deviceUid: String): Result<TicketsResponse> = withContext(Dispatchers.IO) {
        AppLogger.d("REST","fetchTickets")
        try {
            val request = Request.Builder()
                .url("${AuthConstants.TICKETING_BASE}/Tickets")
                .get()
                .applyHeaders(buildTicketingHeaders(token, deviceUid))
                .build()
            val response = httpClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("fetchTickets failed: HTTP ${resp.code}"))
                }
                val body = resp.body?.string() ?: return@withContext Result.failure(RuntimeException("fetchTickets: empty body"))
                Result.success(json.decodeFromString<TicketsResponse>(body))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchTicketQrCode(
        token: String,
        deviceUid: String,
        ticketId: String,
        validationId: String?
    ): Result<TicketQrCodeResponse> = withContext(Dispatchers.IO) {
        AppLogger.d("REST","fetchTicketQrCode ticketId=%s", ticketId)
        try {
            val path = if (validationId.isNullOrBlank()) {
                "Ticket/$ticketId/QrCode"
            } else {
                "Ticket/$ticketId/QrCode/$validationId"
            }
            val request = Request.Builder()
                .url("${AuthConstants.TICKETING_BASE}/$path")
                .get()
                .applyHeaders(buildTicketingHeaders(token, deviceUid))
                .build()
            val response = httpClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("fetchTicketQrCode failed: HTTP ${resp.code}"))
                }
                val body = resp.body?.string() ?: return@withContext Result.failure(RuntimeException("fetchTicketQrCode: empty body"))
                Result.success(json.decodeFromString<TicketQrCodeResponse>(body))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun validateTicket(
        token: String,
        deviceUid: String,
        ticketId: String,
        coordinates: TicketValidateCoordinates? = null,
        runsNr: Int? = null,
        integratedProgressive: Int? = null,
        qrCodeValidationValue: String? = null,
        textValidationValue: String? = null,
        beaconValidationValue: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        AppLogger.d("REST","validateTicket ticketId=%s", ticketId)
        try {
            val body = TicketValidateRequest(
                coordinates = coordinates,
                runsNr = runsNr,
                integratedProgressive = integratedProgressive,
                qrCodeValidationValue = qrCodeValidationValue,
                textValidationValue = textValidationValue,
                beaconValidationValue = beaconValidationValue
            )
            val bodyJson = json.encodeToString(TicketValidateRequest.serializer(), body)
            val request = Request.Builder()
                .url("${AuthConstants.TICKETING_BASE}/Ticket/$ticketId/Validate")
                .post(bodyJson.toRequestBody(jsonMediaType))
                .applyHeaders(buildTicketingHeaders(token, deviceUid))
                .build()
            val response = httpClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    val errorBody = resp.body?.string().orEmpty()
                    return@withContext Result.failure(RuntimeException("validateTicket failed: HTTP ${resp.code} $errorBody"))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchAccountProfile(token: String, deviceUid: String): Result<AccountProfileResponse> = withContext(Dispatchers.IO) {
        AppLogger.d("REST","fetchAccountProfile (legacy)")
        try {
            val request = Request.Builder()
                .url("${AuthConstants.LEGACY_BASE}/app.gateway/api/userservice/v1/Account")
                .get()
                .applyHeaders(buildBaseHeaders(token, deviceUid))
                .build()
            val accountClient = httpClient.newBuilder().readTimeout(10, TimeUnit.SECONDS).build()
            val response = accountClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("fetchAccountProfile failed: HTTP ${resp.code}"))
                }
                val body = resp.body?.string() ?: return@withContext Result.failure(RuntimeException("fetchAccountProfile: empty body"))
                Result.success(json.decodeFromString<AccountProfileResponse>(body))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateAccount(
        token: String,
        deviceUid: String,
        name: String,
        surname: String,
        phone: String,
        phonePrefix: String,
        birthDate: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        AppLogger.d("REST","updateAccount (legacy)")
        try {
            val bodyObj = buildJsonObject {
                put("name", JsonPrimitive(name))
                put("surname", JsonPrimitive(surname))
                put("phone", JsonPrimitive(phone))
                put("phonePrefix", JsonPrimitive(phonePrefix))
                if (birthDate != null) put("birthDate", JsonPrimitive(birthDate))
            }
            val request = Request.Builder()
                .url("${AuthConstants.LEGACY_BASE}/app.gateway/api/userservice/v1/Account")
                .put(bodyObj.toString().toRequestBody(jsonMediaType))
                .applyHeaders(buildBaseHeaders(token, deviceUid))
                .build()
            val response = httpClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    val errorBody = resp.body?.string()
                    val message = if (errorBody != null) {
                        try {
                            val errJson = json.decodeFromString<MigrationResponse>(errorBody)
                            errJson.errorMessage ?: errJson.message
                        } catch (_: Exception) { null }
                    } else null
                    return@withContext Result.failure(RuntimeException(message ?: "Update failed (HTTP ${resp.code})"))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
