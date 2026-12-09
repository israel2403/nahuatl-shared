package mx.edu.orizaba.nahuatlcorpus.shared.domain

import kotlinx.serialization.Serializable

/**
 * How the contributor was asked to say a take. The three takes of a contribution are said
 * differently so the speech model sees variation in speed and intonation for every expression.
 */
@Serializable
public enum class TakeStyle {
    /** The speaker's usual pace and intonation. */
    NORMAL,

    /** Noticeably slower than the first take. */
    SLOWER,

    /** A different intonation than the first take (as a question, with emotion, …). */
    EXPRESSIVE,
    ;

    public companion object {
        /** The fixed order of styles: take 1 normal, take 2 slower, take 3 expressive. */
        public fun forTake(number: TakeNumber): TakeStyle = entries[number.value - 1]

        /** Parses a wire value, or null when unknown. */
        public fun parse(value: String): TakeStyle? = entries.firstOrNull { it.name == value }
    }
}
