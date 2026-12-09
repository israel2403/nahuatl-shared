package mx.edu.orizaba.nahuatlcorpus.shared.dsp

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Level and quality measurements of a mono signal with samples in −1..1. */
public data class AudioMetrics(
    /** Highest absolute sample, in dBFS (−∞ for digital silence, reported as [SILENCE_DB]). */
    val peakDbfs: Double,
    /** RMS level over the whole signal, in dBFS. */
    val rmsDbfs: Double,
    /** Fraction of samples at or above full scale (0..1). */
    val clippedRatio: Double,
    /** Estimated speech-to-noise ratio in dB (loud frames vs. quiet frames). */
    val snrDb: Double,
    /** Duration of the detected speech region in milliseconds (0 if none). */
    val speechMs: Long,
    /** Total duration in milliseconds. */
    val durationMs: Long,
) {
    public companion object {
        /** Level reported for digital silence. */
        public const val SILENCE_DB: Double = -120.0
        private const val CLIP_LEVEL = 0.999f

        /** Measures [samples] recorded at [sampleRate] Hz. */
        public fun of(samples: FloatArray, sampleRate: Int): AudioMetrics {
            require(sampleRate > 0) { "sampleRate must be positive" }
            var peak = 0f
            var sumSquares = 0.0
            var clipped = 0
            for (s in samples) {
                val a = abs(s)
                if (a > peak) peak = a
                if (a >= CLIP_LEVEL) clipped++
                sumSquares += s.toDouble() * s
            }
            val rms = if (samples.isEmpty()) 0.0 else sqrt(sumSquares / samples.size)
            val region = VoiceActivity.speechRegion(samples, sampleRate)
            return AudioMetrics(
                peakDbfs = toDb(peak.toDouble()),
                rmsDbfs = toDb(rms),
                clippedRatio = if (samples.isEmpty()) 0.0 else clipped.toDouble() / samples.size,
                snrDb = VoiceActivity.estimateSnrDb(samples, sampleRate),
                speechMs = region?.let { (it.last - it.first + 1) * 1000L / sampleRate } ?: 0L,
                durationMs = samples.size * 1000L / sampleRate,
            )
        }

        internal fun toDb(amplitude: Double): Double =
            if (amplitude <= 0.0) SILENCE_DB else max(SILENCE_DB, 20 * log10(amplitude))
    }
}

/** Energy-based voice activity detection on 10 ms frames. */
public object VoiceActivity {
    private const val FRAME_MS = 10
    private const val SPEECH_ABOVE_FLOOR_DB = 10.0
    private const val NOISE_PERCENTILE = 0.2
    private const val SPEECH_PERCENTILE = 0.7
    private const val MIN_SPEECH_FRAMES = 10

    /**
     * Sample index range from the first to the last frame whose energy is at least 10 dB above
     * the noise floor (20th percentile frame energy), or `null` if no frame qualifies.
     */
    public fun speechRegion(samples: FloatArray, sampleRate: Int): IntRange? {
        val energies = frameEnergiesDb(samples, sampleRate)
        if (energies.isEmpty()) return null
        val floor = percentile(energies, NOISE_PERCENTILE)
        val threshold = max(floor + SPEECH_ABOVE_FLOOR_DB, AudioMetrics.SILENCE_DB + SPEECH_ABOVE_FLOOR_DB)
        val first = energies.indexOfFirst { it >= threshold }
        if (first < 0) return null
        val last = energies.indexOfLast { it >= threshold }
        val frame = frameLength(sampleRate)
        return (first * frame)..min(samples.lastIndex, (last + 1) * frame - 1)
    }

    /**
     * Speech-to-noise estimate in dB against the noise floor (20th percentile of 10 ms frame energies).
     * The speech level is the larger of the 70th percentile frame and the power mean of the frames
     * detected as speech, so a short word inside a mostly quiet take is still measured by its own level.
     */
    public fun estimateSnrDb(samples: FloatArray, sampleRate: Int): Double {
        val energies = frameEnergiesDb(samples, sampleRate)
        if (energies.isEmpty()) return 0.0
        val floor = percentile(energies, NOISE_PERCENTILE)
        val speech = energies.filter { it >= floor + SPEECH_ABOVE_FLOOR_DB }
        val speechLevel = if (speech.size < MIN_SPEECH_FRAMES) Double.NEGATIVE_INFINITY
        else 10 * log10(speech.sumOf { 10.0.pow(it / 10) } / speech.size)
        return max(0.0, max(percentile(energies, SPEECH_PERCENTILE), speechLevel) - floor)
    }

    internal fun frameLength(sampleRate: Int): Int = max(1, sampleRate * FRAME_MS / 1000)

    internal fun frameEnergiesDb(samples: FloatArray, sampleRate: Int): DoubleArray {
        val frame = frameLength(sampleRate)
        val count = samples.size / frame
        return DoubleArray(count) { f ->
            var sum = 0.0
            for (i in f * frame until (f + 1) * frame) sum += samples[i].toDouble() * samples[i]
            AudioMetrics.toDb(sqrt(sum / frame))
        }
    }

    private fun percentile(values: DoubleArray, p: Double): Double {
        val sorted = values.sorted()
        return sorted[min(sorted.lastIndex, (sorted.size * p).toInt())]
    }
}
