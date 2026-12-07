package it.atm.app.data.remote.rest

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ApiStatus(
    @SerialName("code") val code: Int = 0,
    @SerialName("description") val description: String? = null,
    @SerialName("id") val id: String? = null,
    @SerialName("message") val message: String? = null,
    @SerialName("status") val status: Boolean = false
)

@Serializable
data class ApiEnvelope<T>(
    @SerialName("response") val response: T? = null,
    @SerialName("status") val status: ApiStatus? = null
)

@Serializable
data class SignInRequest(
    @SerialName("userName") val userName: String,
    @SerialName("password") val password: String
)

@Serializable
data class SignInResponse(
    @SerialName("userId") val userId: String? = null,
    @SerialName("resultCode") val resultCode: String? = null
)

@Serializable
data class SignInEnvelope(
    @SerialName("response") val response: SignInResponse? = null,
    @SerialName("status") val status: ApiStatus? = null
)

@Serializable
data class UserIdRequest(
    @SerialName("userId") val userId: String
)

@Serializable
data class IsValidRequest(
    @SerialName("username") val username: String,
    @SerialName("userId") val userId: String
)

@Serializable
data class LoadTicketsRequest(
    @SerialName("language") val language: String,
    @SerialName("userId") val userId: String,
    @SerialName("deviceGuid") val deviceGuid: String
)

@Serializable
data class TicketValidateV2Request(
    @SerialName("userId") val userId: String,
    @SerialName("deviceGuid") val deviceGuid: String,
    @SerialName("ticketId") val ticketId: String,
    @SerialName("coordinates") val coordinates: TicketValidateCoordinates? = null,
    @SerialName("runsNr") val runsNr: Int? = null,
    @SerialName("integratedProgressive") val integratedProgressive: Int? = null,
    @SerialName("qrCodeValidationValue") val qrCodeValidationValue: String? = null,
    @SerialName("textValidationValue") val textValidationValue: String? = null,
    @SerialName("beaconValidationValue") val beaconValidationValue: String? = null
)
