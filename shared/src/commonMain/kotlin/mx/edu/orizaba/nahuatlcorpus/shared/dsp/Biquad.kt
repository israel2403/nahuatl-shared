package mx.edu.orizaba.nahuatlcorpus.shared.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Second-order IIR filter (Direct Form I) with coefficients from the RBJ Audio EQ Cookbook.
 * Create one per signal; [process] keeps state between calls so a signal can be fed in blocks.
 */
public class Biquad private constructor(
    private val b0: Double,
    private val b1: Double,
    private val b2: Double,
    private val a1: Double,
    private val a2: Double,
) {
    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0

    /** Filters [samples] in place. */
    public fun process(samples: FloatArray) {
        for (i in samples.indices) {
            val x = samples[i].toDouble()
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x
            y2 = y1; y1 = y
            samples[i] = y.toFloat()
        }
    }

    /** Clears the filter memory. */
    public fun reset() {
        x1 = 0.0; x2 = 0.0; y1 = 0.0; y2 = 0.0
    }

    public companion object {
        private const val BUTTERWORTH_Q: Double = 0.7071067811865476

        /** High-pass at [cutoffHz] with quality [q] (Butterworth by default). */
        public fun highPass(sampleRate: Int, cutoffHz: Double, q: Double = BUTTERWORTH_Q): Biquad {
            val (cosW, alpha) = prewarp(sampleRate, cutoffHz, q)
            val a0 = 1 + alpha
            return Biquad(
                b0 = (1 + cosW) / 2 / a0,
                b1 = -(1 + cosW) / a0,
                b2 = (1 + cosW) / 2 / a0,
                a1 = -2 * cosW / a0,
                a2 = (1 - alpha) / a0,
            )
        }

        /** Notch at [centerHz] with quality [q] (higher q = narrower notch). */
        public fun notch(sampleRate: Int, centerHz: Double, q: Double = 30.0): Biquad {
            val (cosW, alpha) = prewarp(sampleRate, centerHz, q)
            val a0 = 1 + alpha
            return Biquad(
                b0 = 1 / a0,
                b1 = -2 * cosW / a0,
                b2 = 1 / a0,
                a1 = -2 * cosW / a0,
                a2 = (1 - alpha) / a0,
            )
        }

        private fun prewarp(sampleRate: Int, frequencyHz: Double, q: Double): Pair<Double, Double> {
            require(sampleRate > 0) { "sampleRate must be positive" }
            require(frequencyHz > 0 && frequencyHz < sampleRate / 2.0) { "frequency must be in (0, Nyquist)" }
            require(q > 0) { "q must be positive" }
            val w0 = 2 * PI * frequencyHz / sampleRate
            return cos(w0) to sin(w0) / (2 * q)
        }

        internal fun magnitudeAt(filter: Biquad, sampleRate: Int, frequencyHz: Double): Double {
            val w = 2 * PI * frequencyHz / sampleRate
            val cw = cos(w); val sw = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
            val nr = filter.b0 + filter.b1 * cw + filter.b2 * c2
            val ni = -(filter.b1 * sw + filter.b2 * s2)
            val dr = 1 + filter.a1 * cw + filter.a2 * c2
            val di = -(filter.a1 * sw + filter.a2 * s2)
            return sqrt((nr * nr + ni * ni) / (dr * dr + di * di))
        }
    }
}
