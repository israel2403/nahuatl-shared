package mx.edu.orizaba.nahuatlcorpus.shared.dsp

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Result of [SpeechCleaner.clean]. The input array is never modified. */
public data class CleanedAudio(
    /** Cleaned samples (−1..1). */
    val samples: FloatArray,
    /** Sample rate in Hz (same as the input). */
    val sampleRate: Int,
    /** Metrics of the input. */
    val before: AudioMetrics,
    /** Metrics of the cleaned output. */
    val after: AudioMetrics,
    /** Method identifier stored with derived files. */
    val method: String = SpeechCleaner.METHOD,
    /** Version of the method; changes whenever output for the same input would change. */
    val methodVersion: String = SpeechCleaner.METHOD_VERSION,
) {
    override fun equals(other: Any?): Boolean =
        other is CleanedAudio && sampleRate == other.sampleRate && before == other.before &&
            after == other.after && method == other.method && methodVersion == other.methodVersion &&
            samples.contentEquals(other.samples)

    override fun hashCode(): Int = samples.contentHashCode() * 31 + sampleRate
}

/**
 * The Kotlin cleaning pipeline (plan 05, method `spectral-v1`): DC removal → 70 Hz high-pass →
 * optional 60 Hz hum notches → stationary noise reduction → edge-silence trim → peak
 * normalization to −3 dBFS. Deterministic: the same input always gives the same output.
 */
public class SpeechCleaner(
    private val options: Options = Options(),
    private val noiseReducer: NoiseReducer = NoiseReducer(),
) {
    /** Pipeline switches. */
    public data class Options(
        val highPassHz: Double = 70.0,
        /** Mains frequency to notch (60 Hz in Mexico); `null` disables the notches. */
        val humHz: Double? = 60.0,
        /** Number of hum harmonics to notch, including the fundamental. */
        val humHarmonics: Int = 3,
        val trimSilence: Boolean = true,
        val trimMarginMs: Int = 150,
        val targetPeakDbfs: Double = -3.0,
    )

    /**
     * Cleans [samples] recorded at [sampleRate] Hz. The first [roomToneMs] milliseconds, when > 0,
     * contain only background noise and are used as the noise profile.
     */
    public fun clean(samples: FloatArray, sampleRate: Int, roomToneMs: Int = 0): CleanedAudio {
        require(sampleRate > 0) { "sampleRate must be positive" }
        val before = AudioMetrics.of(samples, sampleRate)
        val work = samples.copyOf()
        removeDcOffset(work)
        Biquad.highPass(sampleRate, options.highPassHz).process(work)
        options.humHz?.let { hum ->
            for (h in 1..options.humHarmonics) {
                val f = hum * h
                if (f < sampleRate / 2.0) Biquad.notch(sampleRate, f).process(work)
            }
        }
        val roomToneSamples = (roomToneMs.toLong() * sampleRate / 1000).toInt()
        var cleaned = noiseReducer.reduce(work, roomToneSamples)
        if (options.trimSilence) cleaned = trim(cleaned, sampleRate, roomToneSamples)
        normalizePeak(cleaned, options.targetPeakDbfs)
        return CleanedAudio(cleaned, sampleRate, before, AudioMetrics.of(cleaned, sampleRate))
    }

    private fun trim(samples: FloatArray, sampleRate: Int, skipStart: Int): FloatArray {
        val region = VoiceActivity.speechRegion(samples, sampleRate) ?: return samples
        val margin = options.trimMarginMs * sampleRate / 1000
        val from = max(max(0, skipStart), region.first - margin).coerceAtMost(samples.size)
        val to = min(samples.size, region.last + 1 + margin)
        return if (from < to) samples.copyOfRange(from, to) else samples
    }

    public companion object {
        /** Method identifier of this pipeline. */
        public const val METHOD: String = "spectral"

        /** Current method version. */
        public const val METHOD_VERSION: String = "v1"

        internal fun removeDcOffset(samples: FloatArray) {
            if (samples.isEmpty()) return
            val mean = samples.sumOf { it.toDouble() } / samples.size
            for (i in samples.indices) samples[i] = (samples[i] - mean).toFloat()
        }

        internal fun normalizePeak(samples: FloatArray, targetDbfs: Double) {
            val peak = samples.maxOfOrNull { abs(it) } ?: return
            if (peak <= 0f) return
            val gain = (10.0.pow(targetDbfs / 20.0) / peak).toFloat()
            for (i in samples.indices) samples[i] *= gain
        }
    }
}

/** Conversions between 16-bit PCM and floating-point samples. */
public object Pcm16 {
    /** PCM16 → −1..1. */
    public fun toFloat(pcm: ShortArray): FloatArray = FloatArray(pcm.size) { pcm[it] / 32768f }

    /** −1..1 → PCM16 with rounding and clipping. */
    public fun fromFloat(samples: FloatArray): ShortArray =
        ShortArray(samples.size) { (samples[it] * 32767f).roundToInt().coerceIn(-32768, 32767).toShort() }
}
