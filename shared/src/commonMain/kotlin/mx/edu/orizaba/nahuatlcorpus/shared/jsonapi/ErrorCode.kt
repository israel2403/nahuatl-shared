package mx.edu.orizaba.nahuatlcorpus.shared.jsonapi

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Stable machine-readable API error catalog.
 * @property httpStatus Default HTTP response status.
 * @property title Stable English description.
 */
@Serializable
public enum class ErrorCode(public val httpStatus: Int, public val title: String) {
    /** Malformed json. */
    MALFORMED_JSON(400, "Malformed json"),
    /** Invalid document. */
    INVALID_DOCUMENT(400, "Invalid document"),
    /** Invalid type. */
    INVALID_TYPE(400, "Invalid type"),
    /** Unsupported field. */
    UNSUPPORTED_FIELD(400, "Unsupported field"),
    /** Unsupported query parameter. */
    UNSUPPORTED_QUERY_PARAMETER(400, "Unsupported query parameter"),
    /** Digest required. */
    DIGEST_REQUIRED(400, "Digest required"),
    /** Resource type conflict. */
    RESOURCE_TYPE_CONFLICT(409, "Resource type conflict"),
    /** Email already registered. */
    EMAIL_ALREADY_REGISTERED(409, "Email already registered"),
    /** Resource already exists. */
    RESOURCE_ALREADY_EXISTS(409, "Resource already exists"),
    /** Version conflict. */
    VERSION_CONFLICT(409, "Version conflict"),
    /** Invalid state transition. */
    INVALID_STATE_TRANSITION(409, "Invalid state transition"),
    /** Contribution not sent yet. */
    CONTRIBUTION_NOT_SENT(409, "Contribution not sent"),
    /** Take already reviewed. */
    TAKE_ALREADY_REVIEWED(409, "Take already reviewed"),
    /** A correction can only be requested for an incorrect take. */
    CORRECTION_NEEDS_INCORRECT_TAKE(409, "Correction needs an incorrect take"),
    /** The account is signed in on another phone; meta names it (deviceName, lastSeenAt, pendingUploads). */
    DEVICE_IN_USE(409, "Device in use"),
    /** Unsupported media type. */
    UNSUPPORTED_MEDIA_TYPE(415, "Unsupported media type"),
    /** Not acceptable. */
    NOT_ACCEPTABLE(406, "Not acceptable"),
    /** Method not allowed. */
    METHOD_NOT_ALLOWED(405, "Method not allowed"),
    /** Request too large. */
    REQUEST_TOO_LARGE(413, "Request too large"),
    /** Required field. */
    REQUIRED_FIELD(422, "Required field"),
    /** Invalid value. */
    INVALID_VALUE(422, "Invalid value"),
    /** Expression already recorded. */
    DUPLICATE_EXPRESSION(422, "Expression already recorded"),
    /** Unknown category. */
    UNKNOWN_CATEGORY(422, "Unknown category"),
    /** Unknown variant. */
    UNKNOWN_VARIANT(422, "Unknown variant"),
    /** Takes incomplete. */
    TAKES_INCOMPLETE(422, "Takes incomplete"),
    /** Duplicate take. */
    DUPLICATE_TAKE(422, "Duplicate take"),
    /** Digest mismatch. */
    DIGEST_MISMATCH(422, "Digest mismatch"),
    /** Audio format unsupported. */
    AUDIO_FORMAT_UNSUPPORTED(422, "Audio format unsupported"),
    /** Audio too short. */
    AUDIO_TOO_SHORT(422, "Audio too short"),
    /** Audio too long. */
    AUDIO_TOO_LONG(422, "Audio too long"),
    /** Audio silent. */
    AUDIO_SILENT(422, "Audio silent"),
    /** Audio corrupt. */
    AUDIO_CORRUPT(422, "Audio corrupt"),
    /** Authentication required. */
    AUTHENTICATION_REQUIRED(401, "Authentication required"),
    /** Invalid credentials. */
    INVALID_CREDENTIALS(401, "Invalid credentials"),
    /** Invalid refresh token. */
    INVALID_REFRESH_TOKEN(401, "Invalid refresh token"),
    /** Account disabled. */
    ACCOUNT_DISABLED(403, "Account disabled"),
    /** Insufficient role. */
    INSUFFICIENT_ROLE(403, "Insufficient role"),
    /** A freed phone may no longer send its recordings (90 days passed, or it was marked stolen). */
    UPLOAD_PERIOD_ENDED(403, "Upload period ended"),
    /** Role assignment forbidden. */
    ROLE_ASSIGNMENT_FORBIDDEN(403, "Role assignment forbidden"),
    /** A specialist cannot review their own contribution. */
    SELF_REVIEW_FORBIDDEN(403, "Self review forbidden"),
    /** Client id not supported. */
    CLIENT_ID_NOT_SUPPORTED(403, "Client id not supported"),
    /** Resource not found. */
    RESOURCE_NOT_FOUND(404, "Resource not found"),
    /** The app is older than the minimum version; meta.minVersionCode says which one is needed. */
    APP_UPDATE_REQUIRED(426, "App update required"),
    /** Too many requests. */
    TOO_MANY_REQUESTS(429, "Too many requests"),
    /** Too many login attempts. */
    TOO_MANY_LOGIN_ATTEMPTS(429, "Too many login attempts"),
    /** Service unavailable. */
    SERVICE_UNAVAILABLE(503, "Service unavailable"),
    /** Internal server error. */
    INTERNAL_ERROR(500, "Internal server error"),
}

private val catalogJson = Json { prettyPrint = true }

/** Generates the checked-in JSON catalog consumed by other repositories. */
public fun errorCatalogJson(): String {
    val catalog = buildJsonArray {
        for (error in ErrorCode.entries) {
            add(buildJsonObject {
                put("code", error.name)
                put("status", error.httpStatus)
                put("title", error.title)
            })
        }
    }
    return catalogJson.encodeToString(catalog) + "\n"
}
