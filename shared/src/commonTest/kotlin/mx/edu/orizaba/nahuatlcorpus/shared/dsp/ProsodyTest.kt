package mx.edu.orizaba.nahuatlcorpus.shared.dsp

import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.time.measureTime
import kotlinx.serialization.json.jsonObject
import mx.edu.orizaba.nahuatlcorpus.shared.api.TakeAttributes
import mx.edu.orizaba.nahuatlcorpus.shared.domain.TakeNumber
import mx.edu.orizaba.nahuatlcorpus.shared.domain.TakeStyle
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.JsonApiJson
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.getOrNull

class ProsodyTest {
    private val rate = Signals.RATE

    /**
     * A spoken-like expression: 0.5 s of quiet, three syllables of [syllableMs] with 120 ms pauses,
     * 0.5 s of quiet. The pitch glides linearly from [startHz] to [endHz] over each syllable.
     */
    private fun utterance(startHz: Double, endHz: Double = startHz, syllableMs: Int = 260): FloatArray {
        val lead = rate / 2
        val syllable = rate * syllableMs / 1000
        val pause = rate * 120 / 1000
        val out = FloatArray(lead * 2 + 3 * syllable + 2 * pause)
        var phase = 0.0
        var i = lead
        repeat(3) { s ->
            for (k in 0 until syllable) {
                val progress = k.toDouble() / syllable
                val f0 = startHz + (endHz - startHz) * progress
                phase += 2 * PI * f0 / rate
                val envelope = sin(PI * progress)
                var v = 0.0
                for (h in 1..12) v += sin(h * phase) / h
                out[i++] = (0.3 * envelope * v / 3.1).toFloat()
            }
            if (s < 2) i += pause
        }
        return Signals.withNoise(out, 30.0)
    }

    private fun prosody(samples: FloatArray) = Prosody.of(samples, rate)

    @Test
    fun measuresTheFundamentalOfASteadyVoice() {
        val measured = prosody(utterance(150.0))

        measured.medianPitchHz shouldNotBe null
        measured.medianPitchHz?.shouldBe(150.0 plusOrMinus 6.0)
        measured.pitchRangeSemitones?.shouldBe(0.0 plusOrMinus 1.0)
        measured.speechMs.toDouble() shouldBe ((3 * 260 + 2 * 120).toDouble() plusOrMinus 60.0)
    }

    @Test
    fun aRisingIntonationHasAWiderPitchRange() {
        val flat = prosody(utterance(150.0))
        val rising = prosody(utterance(140.0, 220.0))

        (rising.pitchRangeSemitones ?: 0.0) - (flat.pitchRangeSemitones ?: 0.0) shouldBe (6.0 plusOrMinus 2.5)
    }

    @Test
    fun silenceHasNoPitchAndNoSpeech() {
        val quiet = prosody(Signals.whiteNoise(rate * 2, 0.0005))

        quiet.medianPitchHz shouldBe null
        quiet.pitchRangeSemitones shouldBe null
    }

    @Test
    fun aSlowerTakeNeedsNoticeablyMoreSpeech() {
        val first = prosody(utterance(150.0))

        TakeVariation.of(TakeStyle.SLOWER, first, prosody(utterance(150.0, syllableMs = 380))) shouldBe TakeVariation.DISTINCT
        TakeVariation.of(TakeStyle.SLOWER, first, prosody(utterance(152.0, syllableMs = 265))) shouldBe TakeVariation.TOO_SIMILAR
    }

    @Test
    fun anExpressiveTakeNeedsADifferentPitchOrMelody() {
        val first = prosody(utterance(150.0))

        TakeVariation.of(TakeStyle.EXPRESSIVE, first, prosody(utterance(190.0))) shouldBe TakeVariation.DISTINCT
        TakeVariation.of(TakeStyle.EXPRESSIVE, first, prosody(utterance(130.0, 210.0))) shouldBe TakeVariation.DISTINCT
        TakeVariation.of(TakeStyle.EXPRESSIVE, first, prosody(utterance(152.0, syllableMs = 300))) shouldBe
            TakeVariation.TOO_SIMILAR
    }

    @Test
    fun withoutEnoughSpeechTheResultIsUnknownAndNormalTakesAreNeverFlagged() {
        val first = prosody(utterance(150.0))
        val quiet = prosody(Signals.whiteNoise(rate * 2, 0.0005))

        TakeVariation.of(TakeStyle.SLOWER, first, quiet) shouldBe TakeVariation.UNKNOWN
        TakeVariation.of(TakeStyle.EXPRESSIVE, quiet, first) shouldBe TakeVariation.UNKNOWN
        TakeVariation.of(TakeStyle.NORMAL, first, first) shouldBe TakeVariation.DISTINCT
    }

    @Test
    fun aThirtySecondTakeIsAnalyzedQuickly() {
        val one = utterance(150.0)
        val long = FloatArray(rate * 30) { one[it % one.size] }

        val elapsed = measureTime { prosody(long) }

        (elapsed.inWholeMilliseconds < 3_000) shouldBe true
    }

    @Test
    fun aShortWordInAQuietTakeIsNotLabelledNoisy() {
        // About 0.8 s of speech inside a 5 s take, 40 dB above a quiet room.
        val word = Signals.voiced(1.3, leadSilence = 0.5).copyOf(rate * 5)
        val take = Signals.withNoise(word, 40.0)

        val metrics = AudioMetrics.of(take, rate)

        metrics.snrDb shouldBe (40.0 plusOrMinus 8.0)
        RecordingQuality.of(metrics) shouldNotBe RecordingQuality.NOISY
    }

    @Test
    fun stylesFollowTheTakeOrderAndParse() {
        (1..3).map { TakeStyle.forTake(requireNotNull(TakeNumber.of(it).getOrNull())) } shouldBe
            listOf(TakeStyle.NORMAL, TakeStyle.SLOWER, TakeStyle.EXPRESSIVE)
        TakeStyle.parse("SLOWER") shouldBe TakeStyle.SLOWER
        TakeStyle.parse("slower") shouldBe null
    }

    @Test
    fun takeStyleIsAnOptionalWireField() {
        val attributes = TakeAttributes(2, "a".repeat(64), 1500, 48_000, -6.0, false, "2026-12-09T10:00:00Z",
            style = TakeStyle.SLOWER)
        val encoded = JsonApiJson.encodeToJsonElement(TakeAttributes.serializer(), attributes).jsonObject

        encoded["style"].toString() shouldBe "\"SLOWER\""
        val old = JsonApiJson.decodeFromJsonElement(TakeAttributes.serializer(),
            kotlinx.serialization.json.JsonObject(encoded - "style"))
        old.style shouldBe null
    }
}
