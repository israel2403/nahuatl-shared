package mx.edu.orizaba.nahuatlcorpus.shared.domain

import kotlin.jvm.JvmInline
import kotlinx.serialization.Serializable
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.ErrorCode
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.Outcome

/** Number of independent takes required to submit. */
public const val REQUIRED_TAKES: Int = 3
/** Maximum WAV upload size in bytes. */
public const val MAX_TAKE_BYTES: Int = 8 * 1024 * 1024
/** Minimum take duration in milliseconds. */
public const val MIN_TAKE_MS: Int = 300
/** Maximum take duration in milliseconds. */
public const val MAX_TAKE_MS: Int = 30_500

private val uuid = Regex("[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}")

/** A contribution UUID. @property value Canonical lowercase UUID. */
@JvmInline
public value class ContributionId private constructor(public val value: String) {
    /** Factory for contribution IDs. */
    public companion object {
        /** Parses a UUID in the standard hyphenated format. */
        public fun parse(value: String): Outcome<ContributionId, ErrorCode> =
            if (uuid.matches(value)) Outcome.Success(ContributionId(value.lowercase()))
            else Outcome.Failure(ErrorCode.INVALID_VALUE)
    }
}

/** An identity-service user UUID. @property value Canonical lowercase UUID. */
@JvmInline
public value class UserId private constructor(public val value: String) {
    /** Factory for user IDs. */
    public companion object {
        /** Parses a UUID in the standard hyphenated format. */
        public fun parse(value: String): Outcome<UserId, ErrorCode> =
            if (uuid.matches(value)) Outcome.Success(UserId(value.lowercase()))
            else Outcome.Failure(ErrorCode.INVALID_VALUE)
    }
}

/** A one-based take number. @property value Number in the required take set. */
@JvmInline
public value class TakeNumber private constructor(public val value: Int) {
    /** Factory for take numbers. */
    public companion object {
        /** Validates a take number. */
        public fun of(value: Int): Outcome<TakeNumber, ErrorCode> =
            if (value in 1..REQUIRED_TAKES) Outcome.Success(TakeNumber(value))
            else Outcome.Failure(ErrorCode.INVALID_VALUE)
    }
}

/** Kind of expression being recorded. */
@Serializable
public enum class ContributionKind {
    /** Single word. */ WORD,
    /** Multiword expression. */ PHRASE,
}

/** Completeness of the Spanish translation. */
@Serializable
public enum class TranslationState {
    /** Full translation. */ COMPLETE,
    /** Partial translation. */ PARTIAL,
    /** Translation pending. */ PENDING,
}

/** Account authorization role. */
@Serializable
public enum class Role {
    /** Records contributions. */ CONTRIBUTOR,
    /** Reviews contributions. */ SPECIALIST,
    /** Administers the service. */ ADMIN,
}

/** Contribution lifecycle. Review transitions are reserved for future service endpoints. */
@Serializable
public enum class ContributionStatus {
    /** Accepting takes. */ RECEIVING,
    /** Waiting for review. */ SUBMITTED,
    /** Being reviewed. */ IN_REVIEW,
    /** Approved for use. */ APPROVED,
    /** Rejected during review. */ REJECTED,
    /** Review requests a correction. */ CORRECTION_REQUESTED;

    /** Whether the lifecycle permits moving directly to [target]. */
    public fun canTransitionTo(target: ContributionStatus): Boolean = when (this) {
        RECEIVING -> target == SUBMITTED
        SUBMITTED -> target == IN_REVIEW
        IN_REVIEW -> target == APPROVED || target == REJECTED || target == CORRECTION_REQUESTED
        APPROVED, REJECTED, CORRECTION_REQUESTED -> false
    }

    /** Returns the destination status or an invalid-transition error. */
    public fun transitionTo(target: ContributionStatus): Outcome<ContributionStatus, ErrorCode> =
        if (canTransitionTo(target)) Outcome.Success(target)
        else Outcome.Failure(ErrorCode.INVALID_STATE_TRANSITION)
}

/**
 * Editable contribution metadata.
 * @property kind Expression kind.
 * @property nahuatlText Original expression.
 * @property translationState Spanish translation completeness.
 * @property spanishText Spanish translation.
 * @property knownWord Word understood in a partial translation.
 * @property knownWordMeaning Spanish meaning of the known word.
 * @property notes Contributor notes.
 * @property categoryCode Selected category.
 * @property variantCode Selected variant.
 */
public data class ContributionDraft(
    val kind: ContributionKind,
    val nahuatlText: String,
    val translationState: TranslationState,
    val spanishText: String? = null,
    val knownWord: String? = null,
    val knownWordMeaning: String? = null,
    val notes: String? = null,
    val categoryCode: String? = null,
    val variantCode: String? = null,
)

/** Invalid draft field. @property pointer JSON Pointer. @property code Validation error. */
public data class FieldViolation(val pointer: String, val code: ErrorCode)

/** Shared draft validation rules. */
public object ContributionDraftValidator {
    /** Returns all invalid fields in stable form order. */
    public fun validate(draft: ContributionDraft): List<FieldViolation> = buildList {
        fun check(field: String, text: String?, required: Boolean = false, max: Int? = null, allowed: Boolean = true) {
            val code = when {
                required && text.isNullOrBlank() -> ErrorCode.REQUIRED_FIELD
                text != null && (!allowed || (max != null && text.length > max)) -> ErrorCode.INVALID_VALUE
                else -> return
            }
            add(FieldViolation("/data/attributes/$field", code))
        }
        val partial = draft.translationState == TranslationState.PARTIAL
        check("nahuatlText", draft.nahuatlText, required = true, max = 500)
        check("spanishText", draft.spanishText, required = draft.translationState == TranslationState.COMPLETE, max = 500)
        check("knownWord", draft.knownWord, max = 200, allowed = partial)
        check("knownWordMeaning", draft.knownWordMeaning, max = 200, allowed = partial)
        check("notes", draft.notes, max = 2000)
        check("categoryCode", draft.categoryCode, required = true)
        check("variantCode", draft.variantCode, required = true)
    }
}
