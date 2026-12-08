package mx.edu.orizaba.nahuatlcorpus.shared.jsonapi

import kotlin.time.Duration
import kotlinx.serialization.json.JsonObject

/**
 * A validation error and its request location.
 * @property code Catalog entry, if understood by this client.
 * @property source Request location.
 */
public data class FieldError(val code: ErrorCode?, val source: ErrorSource?)

/** Classifies failures for clients without exposing server-provided descriptions. */
public sealed interface ApiFailure {
    /** Attribute validation failed. @property errors Individual validation failures. */
    public data class Validation(val errors: List<FieldError>) : ApiFailure

    /** Request conflicts with resource state. @property code Conflict code. @property meta Conflict metadata. */
    public data class Conflict(val code: ErrorCode, val meta: JsonObject) : ApiFailure

    /** Authentication must be renewed. */
    public data object Unauthenticated : ApiFailure

    /** Access was denied. @property code Reason for denial. */
    public data class Forbidden(val code: ErrorCode) : ApiFailure

    /** The resource is unavailable to the caller. */
    public data object NotFound : ApiFailure

    /** The caller must slow down. @property retryAfter Suggested delay. */
    public data class RateLimited(val retryAfter: Duration?) : ApiFailure

    /** A temporary failure. @property cause Safe summary for retry diagnostics. */
    public data class Transient(val cause: String) : ApiFailure

    /** An otherwise unclassified failure. @property status HTTP status. @property code Recognized code. */
    public data class Unexpected(val status: Int, val code: ErrorCode?) : ApiFailure

    /** HTTP error classifier. */
    public companion object {
        /** Classifies an HTTP failure and falls back to status if the body is missing or unknown. */
        public fun from(status: Int, document: JsonApiDocument?, retryAfter: Duration?): ApiFailure {
            val errors = document?.errors.orEmpty()
            val error = errors.firstOrNull()
            val code = knownCode(error?.code)
            return when (status) {
                401 -> Unauthenticated
                403 -> Forbidden(code ?: ErrorCode.INSUFFICIENT_ROLE)
                404 -> NotFound
                409 -> when (code) {
                    null -> Unexpected(status, null)
                    else -> Conflict(code, error?.meta ?: JsonObject(emptyMap()))
                }
                422 -> Validation(errors.map { FieldError(knownCode(it.code), it.source) })
                429 -> RateLimited(retryAfter)
                in 500..599 -> Transient("HTTP $status")
                else -> Unexpected(status, code)
            }
        }

        private fun knownCode(code: String?): ErrorCode? = ErrorCode.entries.firstOrNull { it.name == code }
    }
}
