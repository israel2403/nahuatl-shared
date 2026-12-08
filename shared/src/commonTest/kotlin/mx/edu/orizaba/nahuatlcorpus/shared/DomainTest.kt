package mx.edu.orizaba.nahuatlcorpus.shared

import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import mx.edu.orizaba.nahuatlcorpus.shared.domain.*
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.*

class DomainTest {
    @Test
    fun idsAndTakeNumbers() {
        val id = "AAAAAAAA-BBBB-4CCC-8DDD-EEEEEEEEEEEE"
        assertEquals(id.lowercase(), ContributionId.parse(id).getOrNull()?.value)
        assertEquals(id.lowercase(), UserId.parse(id).getOrNull()?.value)
        assertIs<Outcome.Failure<ErrorCode>>(ContributionId.parse("a-b-c-d-e"))
        assertIs<Outcome.Failure<ErrorCode>>(UserId.parse(""))
        for (number in 0..4) {
            assertEquals(number.takeIf { it in 1..REQUIRED_TAKES }, TakeNumber.of(number).getOrNull()?.value)
        }
    }

    @Test
    fun digestConversionsAndStreaming() {
        val bytes = ByteArray(32) { it.toByte() }
        val digest = assertIs<Outcome.Success<Sha256>>(Sha256.fromBytes(bytes)).value
        assertEquals(bytes.toHexString(), digest.toHex())
        assertEquals(digest, Sha256.fromHex(digest.toHex().uppercase()).getOrNull())
        assertEquals(digest, Sha256.fromBase64(digest.toBase64()).getOrNull())
        assertEquals(digest, Sha256.parseContentDigest(digest.toContentDigest()).getOrNull())
        bytes.fill(0)
        digest.toByteArray()[0] = -1
        assertEquals(1, digest.toByteArray()[1].toInt())
        assertEquals(0, digest.toByteArray()[0].toInt())
        for (result in listOf(Sha256.fromBytes(ByteArray(31)), Sha256.fromHex("a".repeat(63)),
            Sha256.fromBase64("!".repeat(44)), Sha256.parseContentDigest("sha-512=:invalid:"),
            Sha256.parseContentDigest("sha-256=:"), Sha256.parseContentDigest("sha-256=:invalid:"))) {
            assertEquals(Outcome.Failure(ErrorCode.INVALID_VALUE), result)
        }
        assertEquals(Outcome.Failure(ErrorCode.DIGEST_REQUIRED), Sha256.parseContentDigest(null))
        val source = Buffer().apply { write("abc".encodeToByteArray()) }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Sha256.compute(source).getOrNull()?.toHex())
    }

    @Test
    fun allTransitions() {
        val allowed = setOf(
            ContributionStatus.RECEIVING to ContributionStatus.SUBMITTED,
            ContributionStatus.SUBMITTED to ContributionStatus.IN_REVIEW,
            ContributionStatus.IN_REVIEW to ContributionStatus.APPROVED,
            ContributionStatus.IN_REVIEW to ContributionStatus.REJECTED,
            ContributionStatus.IN_REVIEW to ContributionStatus.CORRECTION_REQUESTED,
        )
        for (from in ContributionStatus.entries) {
            for (to in ContributionStatus.entries) {
                val valid = (from to to) in allowed
                assertEquals(valid, from.canTransitionTo(to))
                assertEquals(
                    if (valid) Outcome.Success(to) else Outcome.Failure(ErrorCode.INVALID_STATE_TRANSITION),
                    from.transitionTo(to),
                )
            }
        }
    }

    @Test
    fun validatorBoundariesAndTranslationRules() {
        val draft = ContributionDraft(ContributionKind.WORD, "a".repeat(500), TranslationState.PARTIAL,
            "b".repeat(500), "c".repeat(200), "d".repeat(200), "e".repeat(2000), "category", "variant")
        val validate = ContributionDraftValidator::validate
        assertEquals(emptyList(), validate(draft))
        val invalid = draft.copy(nahuatlText = "a".repeat(501), spanishText = "b".repeat(501),
            knownWord = "c".repeat(201), knownWordMeaning = "d".repeat(201), notes = "e".repeat(2001))
        assertEquals(
            listOf("nahuatlText", "spanishText", "knownWord", "knownWordMeaning", "notes").map {
                FieldViolation("/data/attributes/$it", ErrorCode.INVALID_VALUE)
            },
            validate(invalid),
        )
        for (state in listOf(TranslationState.COMPLETE, TranslationState.PENDING)) {
            val required = if (state == TranslationState.COMPLETE) listOf("spanishText") else emptyList()
            val violations = validate(draft.copy(translationState = state, nahuatlText = " ",
                spanishText = null, categoryCode = null, variantCode = ""))
            assertEquals((listOf("nahuatlText") + required + listOf("categoryCode", "variantCode")).map {
                FieldViolation("/data/attributes/$it", ErrorCode.REQUIRED_FIELD)
            }, violations.filter { it.code == ErrorCode.REQUIRED_FIELD })
            assertEquals(listOf("knownWord", "knownWordMeaning").map {
                FieldViolation("/data/attributes/$it", ErrorCode.INVALID_VALUE)
            }, violations.filter { it.code == ErrorCode.INVALID_VALUE })
        }
    }

    @Test
    fun normalizerRetainsDiacriticsAndOrdersCombiningMarks() {
        NahuatlNormalizer.normalize("  Ā\n\t Ā ") shouldBe "ā ā"
        NahuatlNormalizer.normalize("A") shouldBe "a"
        NahuatlNormalizer.normalize("A\u0302\u0323") shouldBe "ậ"
        NahuatlNormalizer.normalize("İ") shouldBe "i\u0307"
        NahuatlNormalizer.normalize("\u0344") shouldBe "\u0308\u0301"
    }

    @Test
    fun normalizerIsIdempotent() = runTest {
        val units = Arb.element("a", "Ā", "i", "I", "İ", "Ā", "Ả", "\u0323", "\u0302", "Ṏ", "Σ", "\u0344", " ", "\n", "\u00a0", "🐦")
        checkAll(Arb.list(units, 0..100)) { parts ->
            val first = NahuatlNormalizer.normalize(parts.joinToString(""))
            NahuatlNormalizer.normalize(first) shouldBe first
        }
    }
}
