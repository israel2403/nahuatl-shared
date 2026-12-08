package mx.edu.orizaba.nahuatlcorpus.shared.dsp

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Stationary noise reduction: Wiener gain with the decision-directed a-priori SNR estimate
 * (Ephraim–Malah), a gain floor against "musical noise", and frequency smoothing of the gains.
 *
 * The noise spectrum comes from a room-tone segment at the start of the take when one is
 * available, otherwise from the average spectrum of the quietest frames of the take (speech
 * recordings always contain pauses). Removes steady noise (fans, hiss, hum, rain); it is not designed
 * for non-stationary noise such as dogs or other voices.
 */
public class NoiseReducer(
    private val settings: Settings = Settings(),
) {
    /** Tuning parameters; defaults are tuned for speech at 44.1/48 kHz. */
    public data class Settings(
        /** FFT frame size in samples (power of two). */
        val frameSize: Int = 1024,
        /** Smoothing factor of the decision-directed estimate (0..1). */
        val alpha: Double = 0.98,
        /** Lowest gain applied to any bin, in dB (negative). */
        val gainFloorDb: Double = -15.0,
        /** Fraction of the quietest frames averaged as the noise profile when no room tone is given. */
        val quietFrameFraction: Double = 0.2,
        /** Number of neighbouring bins on each side averaged into each gain. */
        val gainSmoothingBins: Int = 1,
    ) {
        init {
            require(alpha in 0.0..1.0) { "alpha must be in [0, 1]" }
            require(gainFloorDb < 0) { "gainFloorDb must be negative" }
            require(quietFrameFraction > 0.0 && quietFrameFraction <= 1.0) { "quietFrameFraction must be in (0, 1]" }
            require(gainSmoothingBins >= 0) { "gainSmoothingBins must be ≥ 0" }
        }
    }

    /**
     * Returns a noise-reduced copy of [samples] (values in −1..1). The first [roomToneSamples]
     * samples, when > 0, are treated as noise only and used for the noise profile.
     */
    public fun reduce(samples: FloatArray, roomToneSamples: Int = 0): FloatArray {
        if (samples.isEmpty()) return FloatArray(0)
        val stft = Stft(settings.frameSize)
        val frames = stft.powerFrames(samples)
        val noise = estimateNoise(frames, stft, roomToneSamples)
        val floor = 10.0.pow(settings.gainFloorDb / 20.0)
        val previousCleanPower = DoubleArray(stft.bins)
        val rawGain = DoubleArray(stft.bins)
        return stft.processFrames(samples) { frameIndex, power ->
            for (k in 0 until stft.bins) {
                val n = max(noise[k], MIN_POWER)
                val posteriori = power[k] / n
                val priori = if (frameIndex == 0) {
                    max(posteriori - 1.0, 0.0)
                } else {
                    settings.alpha * previousCleanPower[k] / n + (1 - settings.alpha) * max(posteriori - 1.0, 0.0)
                }
                rawGain[k] = max(priori / (1.0 + priori), floor)
            }
            val gains = smooth(rawGain, settings.gainSmoothingBins)
            for (k in 0 until stft.bins) previousCleanPower[k] = gains[k] * gains[k] * power[k]
            gains
        }
    }

    private fun estimateNoise(frames: List<DoubleArray>, stft: Stft, roomToneSamples: Int): DoubleArray {
        val bins = stft.bins
        // Frame f covers samples [f*hop - frameSize, f*hop) of the original signal (frameSize of padding).
        val roomToneFrames = frames.indices.filter { f ->
            val end = f * stft.hopSize
            val start = end - stft.frameSize
            start >= 0 && end <= roomToneSamples
        }
        if (roomToneFrames.size >= MIN_ROOM_TONE_FRAMES) {
            return DoubleArray(bins) { k -> roomToneFrames.sumOf { frames[it][k] } / roomToneFrames.size }
        }
        // Frames that touch the zero padding are partly empty; leave them out of the estimate.
        val inner = frames.indices.filter { f -> f * stft.hopSize >= stft.frameSize }.ifEmpty { frames.indices.toList() }
        val count = maxOf(1, (inner.size * settings.quietFrameFraction).toInt())
        val quietest = inner.sortedBy { f -> frames[f].sum() }.take(count)
        return DoubleArray(bins) { k -> quietest.sumOf { frames[it][k] } / quietest.size }
    }

    private fun smooth(values: DoubleArray, radius: Int): DoubleArray {
        if (radius == 0) return values.copyOf()
        return DoubleArray(values.size) { k ->
            val from = max(0, k - radius)
            val to = min(values.lastIndex, k + radius)
            var sum = 0.0
            for (j in from..to) sum += values[j]
            sum / (to - from + 1)
        }
    }

    private companion object {
        const val MIN_POWER = 1e-12
        const val MIN_ROOM_TONE_FRAMES = 3
    }
}
