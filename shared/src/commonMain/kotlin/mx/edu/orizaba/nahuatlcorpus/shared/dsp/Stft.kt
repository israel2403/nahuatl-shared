package mx.edu.orizaba.nahuatlcorpus.shared.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Short-time Fourier analysis/synthesis with a square-root periodic Hann window used for both
 * analysis and synthesis. With [hopSize] = [frameSize] / 4 the windows overlap-add to a constant,
 * which [processFrames] divides out, so an identity [FrameProcessor] reconstructs the input.
 */
public class Stft(public val frameSize: Int = 1024, public val hopSize: Int = frameSize / 4) {
    private val fft = Fft(frameSize)
    private val window = DoubleArray(frameSize) { sqrt(0.5 - 0.5 * cos(2.0 * PI * it / frameSize)) }

    /** Number of non-negative frequency bins per frame. */
    public val bins: Int get() = frameSize / 2 + 1

    init {
        require(hopSize in 1..frameSize && frameSize % hopSize == 0) { "frameSize must be a multiple of hopSize" }
    }

    /**
     * Modifies the spectrum of each frame of [signal] through [processor] and returns the
     * resynthesized signal, same length as the input.
     */
    public fun processFrames(signal: FloatArray, processor: FrameProcessor): FloatArray {
        if (signal.isEmpty()) return FloatArray(0)
        val padded = frameSize
        val total = signal.size + 2 * padded
        val output = DoubleArray(total)
        val norm = DoubleArray(total)
        val re = DoubleArray(frameSize)
        val im = DoubleArray(frameSize)
        val power = DoubleArray(bins)
        var frameIndex = 0
        var start = 0
        while (start + frameSize <= total) {
            for (n in 0 until frameSize) {
                val source = start + n - padded
                val x = if (source in signal.indices) signal[source].toDouble() else 0.0
                re[n] = x * window[n]
                im[n] = 0.0
            }
            fft.forward(re, im)
            for (k in 0 until bins) power[k] = re[k] * re[k] + im[k] * im[k]
            val gains = processor.gains(frameIndex, power)
            require(gains.size == bins) { "processor must return $bins gains" }
            for (k in 0 until bins) {
                val g = gains[k]
                re[k] *= g; im[k] *= g
                if (k in 1 until frameSize / 2) {
                    re[frameSize - k] *= g; im[frameSize - k] *= g
                }
            }
            fft.inverse(re, im)
            for (n in 0 until frameSize) {
                output[start + n] += re[n] * window[n]
                norm[start + n] += window[n] * window[n]
            }
            frameIndex++
            start += hopSize
        }
        return FloatArray(signal.size) { i ->
            val j = i + padded
            if (norm[j] > 1e-9) (output[j] / norm[j]).toFloat() else 0f
        }
    }

    /** Computes per-frame power spectra of [signal] without resynthesis. */
    public fun powerFrames(signal: FloatArray): List<DoubleArray> {
        val frames = mutableListOf<DoubleArray>()
        processFrames(signal) { _, power ->
            frames += power.copyOf()
            DoubleArray(bins) { 1.0 }
        }
        return frames
    }

    /** Callback that returns a gain per bin for one frame, given the frame's power spectrum. */
    public fun interface FrameProcessor {
        /** [power] is only valid during the call; copy it to keep it. */
        public fun gains(frameIndex: Int, power: DoubleArray): DoubleArray
    }
}
