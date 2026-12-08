package mx.edu.orizaba.nahuatlcorpus.shared.dsp

import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.doubles.shouldBeGreaterThan
import io.kotest.matchers.doubles.shouldBeLessThan
import io.kotest.matchers.ints.shouldBeLessThan as intShouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFailsWith

class FftTest {
    @Test
    fun matchesNaiveDft() {
        val n = 64
        val random = Random(7)
        val re = DoubleArray(n) { random.nextDouble(-1.0, 1.0) }
        val im = DoubleArray(n) { random.nextDouble(-1.0, 1.0) }
        val expectedRe = DoubleArray(n)
        val expectedIm = DoubleArray(n)
        for (k in 0 until n) for (t in 0 until n) {
            val a = -2 * PI * k * t / n
            expectedRe[k] += re[t] * cos(a) - im[t] * sin(a)
            expectedIm[k] += re[t] * sin(a) + im[t] * cos(a)
        }
        Fft(n).forward(re, im)
        for (k in 0 until n) {
            re[k] shouldBe (expectedRe[k] plusOrMinus 1e-9)
            im[k] shouldBe (expectedIm[k] plusOrMinus 1e-9)
        }
    }

    @Test
    fun inverseRestoresTheInput() {
        val n = 1024
        val random = Random(3)
        val original = DoubleArray(n) { random.nextDouble(-1.0, 1.0) }
        val re = original.copyOf()
        val im = DoubleArray(n)
        val fft = Fft(n)
        fft.forward(re, im)
        fft.inverse(re, im)
        for (i in 0 until n) {
            re[i] shouldBe (original[i] plusOrMinus 1e-9)
            abs(im[i]) shouldBeLessThan 1e-9
        }
    }

    @Test
    fun rejectsSizesThatAreNotPowersOfTwo() {
        assertFailsWith<IllegalArgumentException> { Fft(1000) }
        assertFailsWith<IllegalArgumentException> { Fft(1) }
    }
}

class BiquadTest {
    private val rate = Signals.RATE

    @Test
    fun highPassAttenuatesRumbleAndPassesSpeech() {
        val hp = Biquad.highPass(rate, 70.0)
        Biquad.magnitudeAt(hp, rate, 20.0) shouldBeLessThan 0.1 // < -20 dB
        Biquad.magnitudeAt(hp, rate, 70.0) shouldBe (0.7071 plusOrMinus 0.01) // -3 dB at cutoff
        Biquad.magnitudeAt(hp, rate, 1000.0) shouldBe (1.0 plusOrMinus 0.01)
    }

    @Test
    fun highPassRemovesALowSineInTheTimeDomain() {
        val signal = Signals.sine(20.0, 1.0)
        Biquad.highPass(rate, 70.0).process(signal)
        val tail = (rate / 2) until signal.size // skip the transient
        Signals.power(signal, tail) shouldBeLessThan Signals.power(Signals.sine(20.0, 1.0)) * 0.01
    }

    @Test
    fun notchRemovesHumOnly() {
        val notch = Biquad.notch(rate, 60.0)
        Biquad.magnitudeAt(notch, rate, 60.0) shouldBeLessThan 0.01
        Biquad.magnitudeAt(notch, rate, 300.0) shouldBe (1.0 plusOrMinus 0.02)
    }

    @Test
    fun resetClearsState() {
        val hp = Biquad.highPass(rate, 70.0)
        val a = Signals.sine(440.0, 0.1)
        val b = a.copyOf()
        hp.process(a)
        hp.reset()
        hp.process(b)
        a.contentEquals(b) shouldBe true
    }

    @Test
    fun rejectsFrequenciesAboveNyquist() {
        assertFailsWith<IllegalArgumentException> { Biquad.highPass(rate, 30_000.0) }
    }
}

class StftTest {
    @Test
    fun identityProcessingReconstructsTheSignal() {
        val signal = Signals.voiced(1.0)
        val stft = Stft(1024)
        val out = stft.processFrames(signal) { _, _ -> DoubleArray(stft.bins) { 1.0 } }
        out.size shouldBe signal.size
        var maxError = 0.0
        for (i in signal.indices) maxError = maxOf(maxError, abs(out[i] - signal[i]).toDouble())
        maxError shouldBeLessThan 1e-4
    }

    @Test
    fun emptySignalGivesEmptyOutput() {
        Stft().processFrames(FloatArray(0)) { _, _ -> DoubleArray(513) }.size shouldBe 0
    }
}

class NoiseReducerTest {
    private val clean = Signals.voiced(3.0)
    private val noisy = Signals.withNoise(clean, snrDb = 5.0)
    private val rate = Signals.RATE

    @Test
    fun improvesSnrByAtLeastSixDb() {
        val out = NoiseReducer().reduce(noisy)
        val before = VoiceActivity.estimateSnrDb(noisy, rate)
        val after = VoiceActivity.estimateSnrDb(out, rate)
        (after - before) shouldBeGreaterThan 6.0
    }

    @Test
    fun usesTheRoomToneProfileWhenGiven() {
        val out = NoiseReducer().reduce(noisy, roomToneSamples = rate / 2)
        (VoiceActivity.estimateSnrDb(out, rate) - VoiceActivity.estimateSnrDb(noisy, rate)) shouldBeGreaterThan 6.0
    }

    @Test
    fun keepsSpeechEnergyWithinThreeDb() {
        val out = NoiseReducer().reduce(noisy)
        val speech = clean.indices.filter { clean[it] != 0f }
        val cleanPower = speech.sumOf { clean[it].toDouble() * clean[it] }
        val outPower = speech.sumOf { out[it].toDouble() * out[it] }
        abs(Signals.db(outPower / cleanPower)) shouldBeLessThan 3.0
    }

    @Test
    fun isDeterministic() {
        NoiseReducer().reduce(noisy).contentEquals(NoiseReducer().reduce(noisy)) shouldBe true
    }

    @Test
    fun doesNotModifyItsInput() {
        val copy = noisy.copyOf()
        NoiseReducer().reduce(noisy)
        noisy.contentEquals(copy) shouldBe true
    }
}

class AudioMetricsTest {
    private val rate = Signals.RATE

    @Test
    fun measuresPeakRmsAndDuration() {
        val m = AudioMetrics.of(Signals.sine(1000.0, 1.0, amplitude = 0.5), rate)
        m.peakDbfs shouldBe (-6.02 plusOrMinus 0.05)
        m.rmsDbfs shouldBe (-9.03 plusOrMinus 0.05)
        m.durationMs shouldBe 1000L
        m.clippedRatio shouldBe 0.0
    }

    @Test
    fun silenceIsReportedAtTheFloor() {
        val m = AudioMetrics.of(FloatArray(rate), rate)
        m.peakDbfs shouldBe AudioMetrics.SILENCE_DB
        m.speechMs shouldBe 0L
    }

    @Test
    fun countsClippedSamples() {
        val x = FloatArray(1000) { if (it < 10) 1f else 0.1f }
        AudioMetrics.of(x, rate).clippedRatio shouldBe (0.01 plusOrMinus 1e-9)
    }

    @Test
    fun speechRegionStartsAfterLeadSilence() {
        val region = VoiceActivity.speechRegion(Signals.withNoise(Signals.voiced(2.0, leadSilence = 0.5), 20.0), rate)
        region shouldNotBe null
        abs(region!!.first - rate / 2) intShouldBeLessThan rate / 20 // within 50 ms
    }
}

class SpeechCleanerTest {
    private val rate = Signals.RATE
    private val noisy = Signals.withNoise(Signals.voiced(3.0), snrDb = 5.0)

    @Test
    fun cleansTrimsAndNormalizes() {
        val result = SpeechCleaner().clean(noisy, rate, roomToneMs = 500)
        result.after.snrDb shouldBeGreaterThan result.before.snrDb + 6.0
        result.after.peakDbfs shouldBe (-3.0 plusOrMinus 0.01)
        result.samples.size intShouldBeLessThan noisy.size // lead silence trimmed
        result.method shouldBe "spectral"
        result.methodVersion shouldBe "v1"
    }

    @Test
    fun removesDcOffset() {
        val x = FloatArray(1000) { 0.25f }
        SpeechCleaner.removeDcOffset(x)
        x.all { abs(it) < 1e-6f } shouldBe true
    }

    @Test
    fun isDeterministicAndLeavesTheInputUntouched() {
        val copy = noisy.copyOf()
        val a = SpeechCleaner().clean(noisy, rate)
        val b = SpeechCleaner().clean(noisy, rate)
        a shouldBe b
        noisy.contentEquals(copy) shouldBe true
    }

    @Test
    fun pcm16RoundTripsWithinOneStep() {
        val pcm = ShortArray(2000) { ((it * 37) % 65536 - 32768).toShort() }
        val back = Pcm16.fromFloat(Pcm16.toFloat(pcm))
        for (i in pcm.indices) abs(back[i] - pcm[i]) intShouldBeLessThan 2
    }
}

class RecordingQualityTest {
    private fun metrics(peak: Double, clipped: Double = 0.0, snr: Double = 30.0, speechMs: Long = 1000) =
        AudioMetrics(peak, peak - 10, clipped, snr, speechMs, 2000)

    @Test
    fun classifiesEachCase() {
        RecordingQuality.of(metrics(-60.0)) shouldBe RecordingQuality.SILENT
        RecordingQuality.of(metrics(-6.0, speechMs = 100)) shouldBe RecordingQuality.TOO_SHORT
        RecordingQuality.of(metrics(-0.1, clipped = 0.01)) shouldBe RecordingQuality.CLIPPED
        RecordingQuality.of(metrics(-35.0)) shouldBe RecordingQuality.LOW_VOLUME
        RecordingQuality.of(metrics(-6.0, snr = 5.0)) shouldBe RecordingQuality.NOISY
        RecordingQuality.of(metrics(-20.0)) shouldBe RecordingQuality.ACCEPTABLE
        RecordingQuality.of(metrics(-6.0)) shouldBe RecordingQuality.OPTIMAL
    }

    @Test
    fun onlySilenceBlocksConfirmation() {
        RecordingQuality.entries.filterNot { it.canConfirm } shouldBe listOf(RecordingQuality.SILENT)
    }

    @Test
    fun syntheticTakesGetTheExpectedLabel() {
        val good = SpeechCleaner.run { Signals.withNoise(Signals.voiced(2.0, amplitude = 0.6), 25.0) }
        RecordingQuality.of(AudioMetrics.of(good, Signals.RATE)) shouldBe RecordingQuality.OPTIMAL
        val quiet = Signals.withNoise(Signals.voiced(2.0, amplitude = 0.01), 25.0)
        RecordingQuality.of(AudioMetrics.of(quiet, Signals.RATE)) shouldBe RecordingQuality.LOW_VOLUME
    }
}
