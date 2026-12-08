package mx.edu.orizaba.nahuatlcorpus.shared.jsonapi

/** The result of an operation with an expected, typed failure. */
public sealed interface Outcome<out T, out E> {
    /** Successful result. @property value Result value. */
    public data class Success<T>(val value: T) : Outcome<T, Nothing>

    /** Failed result. @property error Failure reason. */
    public data class Failure<E>(val error: E) : Outcome<Nothing, E>
}

/** Transforms the success value. */
public inline fun <T, E, R> Outcome<T, E>.map(transform: (T) -> R): Outcome<R, E> =
    fold({ Outcome.Success(transform(it)) }, { Outcome.Failure(it) })

/** Chains an operation that can fail with the same error type. */
public inline fun <T, E, R> Outcome<T, E>.flatMap(transform: (T) -> Outcome<R, E>): Outcome<R, E> =
    fold(transform, { Outcome.Failure(it) })

/** Evaluates the branch corresponding to the result. */
public inline fun <T, E, R> Outcome<T, E>.fold(success: (T) -> R, failure: (E) -> R): R =
    when (this) {
        is Outcome.Success -> success(value)
        is Outcome.Failure -> failure(error)
    }

/** Returns the success value, or null on failure. */
public fun <T, E> Outcome<T, E>.getOrNull(): T? = fold({ it }, { null })
