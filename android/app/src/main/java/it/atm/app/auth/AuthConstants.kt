package it.atm.app.auth

object AuthConstants {
    // New app.atm.it API (official app 18.0.0)
    const val BASE_URL = "https://app.atm.it"
    const val APIM_KEY = "8b21b3eb61ec4f599b6a8b3095707aeb"
    const val USER_AGENT = "Dart/3.12 (dart:io)"

    const val SIGNIN_PATH = "/atm-user-ms/v1/api/users/signin"
    const val IS_VALID_PATH = "/atm-user-ms/v1/api/users/isvalid"
    const val PROFILE_PATH = "/atm-user-ms/v1/api/users/getprofiledata"
    const val LOAD_TICKETS_PATH = "/atm-smart-ticketing-ms/v3/loadTickets"
    const val VALIDATE_TICKET_PATH = "/atm-smart-ticketing-ms/v3/tickets/validate"
    const val DELETE_TICKET_PATH = "/atm-smart-ticketing-ms/v3/tickets/delete"
    const val TICKETS_BY_USER_PATH = "/atm-solariq-ms/v1/getTicketsByUser"

    // Legacy app.gateway endpoints (subscriptions migration still uses these; slated for removal)
    const val LEGACY_BASE = "https://be.atm.it"
    const val TICKETING_BASE = "https://be.atm.it/app.gateway/api/transport.ticketing/v5"
    const val PASSES_BASE = "https://be.atm.it/app.gateway/api/transport.passes/"

    // Legacy OIDC client id, only used in the legacy `client` header on retired endpoints
    const val CLIENT_ID = "atmmi"

    const val VTS_URL = "https://api.atm.it/vts/v1"
    const val SYSTEM_TYPE = "3"
    const val SYSTEM_SUBTYPE = "1"
    const val APP_KEY = "f4f334fa7de09628053d0ab7d94b8dd9"
    const val APP_NAME = "it.atm.appmobile"
    const val SDK_VERSION = "2.9.128"
    const val CERT_SUBJECT_DN = "CN=Roberto Carreri, OU=DSIT, O=ATM, L=Milano, ST=MI, C=IT"
    const val CERT_SHA256_B64 = "5mSEGV/qWj4WT1+xwZCFkAKAvLFe/Fti9VSrU2MmE0Y="
    const val CERT_SERIAL = "1417235406"

    const val APP_VERSION = "18.0.0"
    const val APP_BUILD = "18.0.0+2026111115"

    const val NS_SOAP = "http://www.w3.org/2003/05/soap-envelope"
    const val NS_ADDR = "http://www.w3.org/2005/08/addressing"
    const val NS_AEP = "http://www.aep-italia.it/vts/"
    const val NS_VTSR = "http://tempuri.org/"
    const val NS_VTSF = "http://schemas.datacontract.org/2004/07/VTS_Frontend"

    const val SOAP_INIT_SESSION = "http://tempuri.org/IServiceVtsFrontend/vts_InitSession"
    const val SOAP_CLOSE_SESSION = "http://tempuri.org/IServiceVtsFrontend/vts_CloseSession"
    const val SOAP_REQUEST_FUNCTION = "http://tempuri.org/IServiceVtsFrontend/vts_RequestFunction"

    val MIGRATION_ERRORS: Map<String, String> = mapOf(
        "AepMig_MaxDailyMigKo" to "Maximum daily migrations reached. Try again tomorrow.",
        "AepMig_MaxMonthlyMigKo" to "Maximum monthly migrations reached. Try again next month.",
        "AepMig_MaxMigKo" to "Maximum number of migrations reached.",
        "AepMig_NoMigAvailable" to "No migrations available.",
        "AepMig_MigAlreadyInProgress" to "A migration is already in progress.",
        "AepMig_GenericError" to "Generic migration error.",
        "AepMig_DeviceNotFound" to "Device not found.",
        "AepMig_InvalidCarrier" to "Invalid carrier code."
    )
}
