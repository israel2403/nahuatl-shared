package mx.edu.orizaba.nahuatlcorpus.shared.domain

import kotlin.io.encoding.Base64
import kotlin.jvm.JvmInline
import kotlinx.io.IOException
import kotlinx.io.Source
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.ErrorCode
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.Outcome
import org.kotlincrypto.hash.sha2.SHA256

/** Immutable 32-byte SHA-256 digest, with canonical hexadecimal storage. */
@JvmInline
public value class Sha256 private constructor(private val hex: String) {
    /** Returns a fresh copy of the digest bytes. */
    public fun toByteArray(): ByteArray = hex.hexToByteArray()

    /** Formats the digest as lowercase hexadecimal. */
    public fun toHex(): String = hex

    /** Formats the digest as padded standard Base64. */
    public fun toBase64(): String = Base64.encode(toByteArray())

    /** Formats an HTTP Content-Digest value for SHA-256. */
    public fun toContentDigest(): String = "sha-256=:${toBase64()}:"

    /** SHA-256 factories and streaming computation. */
    public companion object {
        /** Wraps a 32-byte digest without retaining the input array. */
        public fun fromBytes(bytes: ByteArray): Outcome<Sha256, ErrorCode> =
            if (bytes.size == 32) Outcome.Success(Sha256(bytes.toHexString()))
            else Outcome.Failure(ErrorCode.INVALID_VALUE)

        /** Parses a 64-digit hexadecimal digest. */
        public fun fromHex(hex: String): Outcome<Sha256, ErrorCode> =
            if (hex.length == 64 && hex.all { it in "0123456789abcdefABCDEF" }) {
                Outcome.Success(Sha256(hex.lowercase()))
            } else Outcome.Failure(ErrorCode.INVALID_VALUE)

        /** Parses a canonical padded Base64 digest. */
        public fun fromBase64(encoded: String): Outcome<Sha256, ErrorCode> {
            if (encoded.length != 44) return Outcome.Failure(ErrorCode.INVALID_VALUE)
            val bytes = try {
                Base64.decode(encoded)
            } catch (_: IllegalArgumentException) {
                return Outcome.Failure(ErrorCode.INVALID_VALUE)
            }
            return if (Base64.encode(bytes) == encoded) fromBytes(bytes)
            else Outcome.Failure(ErrorCode.INVALID_VALUE)
        }

        /** Parses the supported SHA-256 Content-Digest header. A missing header is a separate error. */
        public fun parseContentDigest(header: String?): Outcome<Sha256, ErrorCode> {
            val value = header?.trim()
            if (value.isNullOrEmpty()) return Outcome.Failure(ErrorCode.DIGEST_REQUIRED)
            if (!value.startsWith("sha-256=:") || !value.endsWith(':')) {
                return Outcome.Failure(ErrorCode.INVALID_VALUE)
            }
            return fromBase64(value.removePrefix("sha-256=:").dropLast(1))
        }

        /** Hashes all remaining bytes without closing the caller-owned source. */
        public fun compute(source: Source): Outcome<Sha256, ErrorCode> = try {
            val digest = SHA256()
            val buffer = ByteArray(8192)
            while (!source.exhausted()) {
                val count = source.readAtMostTo(buffer, 0, buffer.size)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
            fromBytes(digest.digest())
        } catch (_: IOException) {
            Outcome.Failure(ErrorCode.AUDIO_CORRUPT)
        } catch (_: IllegalStateException) {
            Outcome.Failure(ErrorCode.AUDIO_CORRUPT)
        }
    }
}
