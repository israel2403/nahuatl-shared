package mx.edu.orizaba.nahuatlcorpus.shared.dsp

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import mx.edu.orizaba.nahuatlcorpus.shared.domain.TakeStyle

/**
 * Speed and intonation of a take, enough to tell whether two takes were said differently.
 * @property speechMs Duration of the detected speech region.
 * @property medianPitchHz Median fundamental frequency of voiced frames, or null when too few were voiced.
 * @property pitchRangeSemitones Spread of the pitch (10th to 90th percentile) in semitones, or null.
 * @property voicedFrames Number of 10 ms frames where a pitch was found.
 */
public data class Prosody(
    val speechMs: Long,
    val medianPitchHz: Double?,
    val pitchRangeSemitones: Double?,
    val voicedFrames: Int,
) {
    public companion object {
        private const val ANALYSIS_RATE = 8_000
        private const val FRAME_MS = 40
        private const val HOP_MS = 10
        private const val MIN_PITCH_HZ = 70.0
        private const val MAX_PITCH_HZ = 400.0
        private const val VOICING_THRESHOLD = 0.6
        private const val MIN_VOICED_FRAMES = 10
        private const val OCTAVE_TOLERANCE = 0.9

        /** Measures [samples] recorded at [sampleRate] Hz (mono, −1..1). */
        public fun of(samples: FloatArray, sampleRate: Int): Prosody {
            require(sampleRate > 0) { "sampleRate must be positive" }
            val region = VoiceActivity.speechRegion(samples, sampleRate)
                ?: return Prosody(0, null, null, 0)
            val speechMs = (region.last - region.first + 1) * 1000L / sampleRate
            val pitches = pitchTrack(decimate(samples, sampleRate, region))
            if (pitches.size < MIN_VOICED_FRAMES) return Prosody(speechMs, null, null, pitches.size)
            val sorted = pitches.sorted()
            val median = sorted[sorted.size / 2]
            val low = sorted[(sorted.size * 0.1).toInt()]
            val high = sorted[min(sorted.lastIndex, (sorted.size * 0.9).toInt())]
            return Prosody(speechMs, median, semitones(high, low), pitches.size)
        }

        internal fun semitones(a: Double, b: Double): Double = 12 * ln(a / b) / ln(2.0)

        /** Box-filters and resamples the speech region to 8 kHz; enough for pitch up to 400 Hz. */
        private fun decimate(samples: FloatArray, sampleRate: Int, region: IntRange): FloatArray {
            val step = max(1.0, sampleRate.toDouble() / ANALYSIS_RATE)
            val count = ((region.last - region.first + 1) / step).toInt()
            return FloatArray(count) { i ->
                val start = region.first + (i * step).toInt()
                val end = min(region.last + 1, region.first + ((i + 1) * step).toInt())
                var sum = 0f
                for (j in start until max(start + 1, end)) sum += samples[min(j, region.last)]
                sum / max(1, end - start)
            }
        }

        /** Normalized autocorrelation pitch per frame; only clearly voiced frames are kept. */
        private fun pitchTrack(x: FloatArray): List<Double> {
            val rate = ANALYSIS_RATE
            val frame = rate * FRAME_MS / 1000
            val hop = rate * HOP_MS / 1000
            val minLag = (rate / MAX_PITCH_HZ).toInt()
            val maxLag = (rate / MIN_PITCH_HZ).toInt()
            if (x.size < frame + maxLag + 1) return emptyList()
            val energies = DoubleArray((x.size - frame - maxLag - 1) / hop + 1) { f ->
                var e = 0.0
                for (i in f * hop until f * hop + frame) e += x[i].toDouble() * x[i]
                e
            }
            // Ignore the quietest frames (pauses inside the speech region).
            val loud = energies.sortedArray()[energies.size / 4] * 2
            val result = ArrayList<Double>()
            for (f in energies.indices) {
                if (energies[f] <= loud || energies[f] <= 1e-9) continue
                val start = f * hop
                val scores = DoubleArray(maxLag + 2)
                for (lag in minLag..maxLag + 1) {
                    var cross = 0.0
                    var shifted = 0.0
                    for (i in start until start + frame) {
                        cross += x[i].toDouble() * x[i + lag]
                        shifted += x[i + lag].toDouble() * x[i + lag]
                    }
                    scores[lag] = if (shifted > 0) cross / sqrt(energies[f] * shifted) else 0.0
                }
                val best = (minLag..maxLag).maxOf { scores[it] }
                // Multiples of the period correlate almost as well; the shortest strong peak is the pitch.
                val bestLag = (minLag..maxLag).firstOrNull { lag ->
                    scores[lag] >= OCTAVE_TOLERANCE * best && scores[lag] >= scores[lag - 1] && scores[lag] >= scores[lag + 1]
                } ?: -1
                if (best >= VOICING_THRESHOLD && bestLag > 0) result += rate.toDouble() / bestLag
            }
            return result
        }
    }
}

/** Whether a take differs enough from the first take in the way its [TakeStyle] asks. */
public enum class TakeVariation {
    /** Said differently, as requested (or nothing to compare). */
    DISTINCT,

    /** Sounds like the first take; the app suggests recording it again. */
    TOO_SIMILAR,

    /** Not enough speech or voicing to judge; treated like [DISTINCT]. */
    UNKNOWN,
    ;

    public companion object {
        /** A slower take must have at least this much more speech than the first take. */
        public const val MIN_SLOWER_RATIO: Double = 1.15

        /** An expressive take must move its median pitch at least this much … */
        public const val MIN_PITCH_SHIFT_SEMITONES: Double = 1.5

        /** … or change its pitch range at least this much. */
        public const val MIN_RANGE_CHANGE_SEMITONES: Double = 2.0

        private const val MIN_SPEECH_MS = 300L

        /** Compares a take said in [style] with the first (normal) take. */
        public fun of(style: TakeStyle, first: Prosody, take: Prosody): TakeVariation = when (style) {
            TakeStyle.NORMAL -> DISTINCT
            TakeStyle.SLOWER -> when {
                first.speechMs < MIN_SPEECH_MS || take.speechMs < MIN_SPEECH_MS -> UNKNOWN
                take.speechMs >= first.speechMs * MIN_SLOWER_RATIO -> DISTINCT
                else -> TOO_SIMILAR
            }
            TakeStyle.EXPRESSIVE -> {
                val firstPitch = first.medianPitchHz
                val takePitch = take.medianPitchHz
                val firstRange = first.pitchRangeSemitones
                val takeRange = take.pitchRangeSemitones
                if (firstPitch == null || takePitch == null || firstRange == null || takeRange == null) UNKNOWN
                else if (abs(Prosody.semitones(takePitch, firstPitch)) >= MIN_PITCH_SHIFT_SEMITONES ||
                    abs(takeRange - firstRange) >= MIN_RANGE_CHANGE_SEMITONES
                ) DISTINCT
                else TOO_SIMILAR
            }
        }
    }
}
