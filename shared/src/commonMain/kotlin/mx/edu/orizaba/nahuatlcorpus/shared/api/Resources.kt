package mx.edu.orizaba.nahuatlcorpus.shared.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import mx.edu.orizaba.nahuatlcorpus.shared.domain.ContributionDraft
import mx.edu.orizaba.nahuatlcorpus.shared.domain.ContributionId
import mx.edu.orizaba.nahuatlcorpus.shared.domain.ContributionKind
import mx.edu.orizaba.nahuatlcorpus.shared.domain.ContributionStatus
import mx.edu.orizaba.nahuatlcorpus.shared.domain.Role
import mx.edu.orizaba.nahuatlcorpus.shared.domain.Sha256
import mx.edu.orizaba.nahuatlcorpus.shared.domain.TakeNumber
import mx.edu.orizaba.nahuatlcorpus.shared.domain.TakeStyle
import mx.edu.orizaba.nahuatlcorpus.shared.domain.TranslationState
import mx.edu.orizaba.nahuatlcorpus.shared.domain.UserId
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.ErrorCode
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.JsonApiJson
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.Outcome
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.Relationship
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.ResourceIdentifier
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.ResourceObject
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.flatMap
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.map
import kotlinx.serialization.SerializationException

/**
 * Contribution wire attributes. Category, variant, and takes use resource relationships.
 * @property kind Expression kind.
 * @property nahuatlText Expression as recorded.
 * @property translationState Spanish translation completeness.
 * @property spanishText Full or partial translation text.
 * @property knownWord Word understood in a partial translation.
 * @property knownWordMeaning Meaning of the known word.
 * @property notes Contributor notes.
 * @property recordedAt Recording time in ISO-8601 UTC.
 * @property deviceInfo Recording device information.
 * @property publicCode Human-readable registration code assigned by the server.
 * @property status Lifecycle status assigned by the server.
 */
@Serializable
public data class ContributionAttributes(
    val kind: ContributionKind,
    val nahuatlText: String,
    val translationState: TranslationState,
    val spanishText: String? = null,
    val knownWord: String? = null,
    val knownWordMeaning: String? = null,
    val notes: String? = null,
    val recordedAt: String? = null,
    val deviceInfo: String? = null,
    val publicCode: String? = null,
    val status: ContributionStatus? = null,
)

/**
 * Take wire attributes.
 * @property number Take number in the contribution.
 * @property sha256 SHA-256 encoded as hexadecimal.
 * @property durationMs Duration in milliseconds.
 * @property sampleRate Sample rate in Hz.
 * @property peakDbfs Peak amplitude in dBFS.
 * @property clipped Whether clipping was detected.
 * @property uploadedAt Upload time in ISO-8601 UTC.
 * @property cleaned Information about the cleaned version.
 * @property style How the contributor was asked to say the take; null for takes stored before styles existed.
 */
@Serializable
public data class TakeAttributes(
    val number: Int,
    val sha256: String,
    val durationMs: Long,
    val sampleRate: Int,
    val peakDbfs: Double,
    val clipped: Boolean,
    val uploadedAt: String,
    val cleaned: CleanedTakeAttributes? = null,
    val style: TakeStyle? = null,
)

/** Cleaning metadata. @property status Processing state. @property method Cleaning algorithm.
 * @property methodVersion Algorithm version. @property snrGainDb SNR improvement in dB.
 */
@Serializable
public data class CleanedTakeAttributes(
    val status: CleaningStatus,
    val method: String? = null,
    val methodVersion: String? = null,
    val snrGainDb: Double? = null,
)

/** Processing state of a cleaned version. */
@Serializable
public enum class CleaningStatus {
    /** Awaiting processing. */ PENDING,
    /** Cleaned version is available. */ DONE,
    /** Cleaning failed. */ FAILED,
}

/** Category catalog fields. @property labelEs Spanish label. @property sortOrder Display order.
 * @property active Whether selectable for new contributions.
 */
@Serializable
public data class CategoryAttributes(val labelEs: String, val sortOrder: Int, val active: Boolean)

/** Variant catalog fields. @property labelEs Spanish label. @property region Geographic region.
 * @property sortOrder Display order. @property active Whether selectable for new contributions.
 */
@Serializable
public data class VariantAttributes(val labelEs: String, val region: String?, val sortOrder: Int, val active: Boolean)

/**
 * Session wire attributes. The user is linked through the user relationship.
 * @property accessToken Bearer access token.
 * @property accessTokenExpiresAt Access expiry in ISO-8601 UTC.
 * @property refreshToken Refresh credential.
 * @property refreshTokenExpiresAt Refresh expiry in ISO-8601 UTC.
 */
@Serializable
public data class SessionAttributes(
    val accessToken: String,
    val accessTokenExpiresAt: String,
    val refreshToken: String,
    val refreshTokenExpiresAt: String,
) {
    override fun toString(): String = "SessionAttributes(accessTokenExpiresAt=$accessTokenExpiresAt, " +
        "refreshTokenExpiresAt=$refreshTokenExpiresAt)"
}

/**
 * User wire attributes, including the fields returned by existing registration.
 * @property fullname Account display name.
 * @property email Account email.
 * @property roles Assigned roles when included in the representation.
 * @property status Account status.
 * @property defaultVariant Default recording variant code.
 * @property createdAt Creation time in ISO-8601 UTC.
 */
@Serializable
public data class UserAttributes(
    val fullname: String,
    val email: String,
    val roles: List<Role>? = null,
    val status: String? = null,
    val defaultVariant: String? = null,
    val createdAt: String? = null,
)

/** Validated identity and digest of a take. @property number Take number. @property sha256 Digest. */
public data class TakeKey(val number: TakeNumber, val sha256: Sha256)

/** Encodes an editable contribution as a JSON:API resource. */
public fun ContributionDraft.toResource(
    id: ContributionId? = null,
    recordedAt: String? = null,
    deviceInfo: String? = null,
): ResourceObject<ContributionAttributes> = ResourceObject(
    type = "contributions",
    id = id?.value,
    attributes = ContributionAttributes(
        kind, nahuatlText, translationState, spanishText, knownWord, knownWordMeaning, notes,
        recordedAt = recordedAt, deviceInfo = deviceInfo,
    ),
    relationships = buildMap {
        categoryCode?.let { put("category", relationship("categories", it)) }
        variantCode?.let { put("variant", relationship("variants", it)) }
    }.ifEmpty { null },
)

/** Decodes editable contribution fields and to-one catalog relationships. */
public fun ResourceObject<ContributionAttributes>.toDraft(): Outcome<ContributionDraft, ErrorCode> {
    if (type != "contributions") return Outcome.Failure(ErrorCode.RESOURCE_TYPE_CONFLICT)
    val fields = attributes ?: return Outcome.Failure(ErrorCode.INVALID_DOCUMENT)
    return relatedId("category", "categories").flatMap { category ->
        relatedId("variant", "variants").map { variant ->
            ContributionDraft(
                fields.kind, fields.nahuatlText, fields.translationState, fields.spanishText,
                fields.knownWord, fields.knownWordMeaning, fields.notes, category, variant,
            )
        }
    }
}

/** Validates the UUID of a contribution resource. */
public fun ResourceObject<ContributionAttributes>.contributionId(): Outcome<ContributionId, ErrorCode> =
    if (type == "contributions") ContributionId.parse(id.orEmpty())
    else Outcome.Failure(ErrorCode.RESOURCE_TYPE_CONFLICT)

/** Validates the UUID of a user resource. */
public fun ResourceObject<UserAttributes>.userId(): Outcome<UserId, ErrorCode> =
    if (type == "users") UserId.parse(id.orEmpty()) else Outcome.Failure(ErrorCode.RESOURCE_TYPE_CONFLICT)

/** Resolves the user linked to a session. */
public fun ResourceObject<SessionAttributes>.sessionUserId(): Outcome<UserId, ErrorCode> {
    if (type != "sessions") return Outcome.Failure(ErrorCode.RESOURCE_TYPE_CONFLICT)
    return relatedId("user", "users").flatMap { UserId.parse(it.orEmpty()) }
}

/** Parses the take index and immutable digest. */
public fun TakeAttributes.toTakeKey(): Outcome<TakeKey, ErrorCode> =
    TakeNumber.of(number).flatMap { take -> Sha256.fromHex(sha256).map { TakeKey(take, it) } }

/** Updates the take number and digest from validated domain values. */
public fun TakeAttributes.withTakeKey(key: TakeKey): TakeAttributes =
    copy(number = key.number.value, sha256 = key.sha256.toHex())

private fun relationship(type: String, id: String) =
    Relationship(JsonApiJson.encodeToJsonElement(ResourceIdentifier(type, id)))

private fun ResourceObject<*>.relatedId(name: String, type: String): Outcome<String?, ErrorCode> {
    val link = relationships?.get(name)?.data ?: return Outcome.Success(null)
    val identifier = try {
        JsonApiJson.decodeFromJsonElement<ResourceIdentifier?>(link)
    } catch (_: SerializationException) {
        return Outcome.Failure(ErrorCode.INVALID_DOCUMENT)
    }
    return when {
        identifier == null -> Outcome.Success(null)
        identifier.type != type -> Outcome.Failure(ErrorCode.RESOURCE_TYPE_CONFLICT)
        else -> Outcome.Success(identifier.id)
    }
}
