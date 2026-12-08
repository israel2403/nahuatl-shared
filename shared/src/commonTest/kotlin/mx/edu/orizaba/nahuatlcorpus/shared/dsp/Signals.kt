package mx.edu.orizaba.nahuatlcorpus.shared.dsp

import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Deterministic synthetic signals for DSP tests (no real recordings in the repo). */
internal object Signals {
    const val RATE = 48_000

    /** Sine wave. */
    fun sine(freq: Double, seconds: Double, amplitude: Double = 0.5, rate: Int = RATE): FloatArray =
        FloatArray((seconds * rate).toInt()) { (amplitude * sin(2 * PI * freq * it / rate)).toFloat() }

    /**
     * Speech-like signal: harmonics of a 150 Hz fundamental up to 4 kHz with 1/h amplitudes,
     * in "syllables" of 250 ms separated by 150 ms gaps, starting after [leadSilence] seconds.
     */
    fun voiced(seconds: Double, leadSilence: Double = 0.5, amplitude: Double = 0.4, rate: Int = RATE): FloatArray {
        val n = (seconds * rate).toInt()
        val out = FloatArray(n)
        val harmonics = (1..26).map { it * 150.0 }
        val norm = harmonics.indices.sumOf { 1.0 / (it + 1) }
        for (i in 0 until n) {
            val t = i.toDouble() / rate - leadSilence
            if (t < 0) continue
            val cycle = t % 0.4
            if (cycle > 0.25) continue
            val envelope = sin(PI * cycle / 0.25)
            var v = 0.0
            harmonics.forEachIndexed { h, f -> v += sin(2 * PI * f * t) / (h + 1) }
            out[i] = (amplitude * envelope * v / norm).toFloat()
        }
        return out
    }

    /** Gaussian white noise with standard deviation [sigma] (Box–Muller, fixed seed). */
    fun whiteNoise(count: Int, sigma: Double, seed: Int = 42): FloatArray {
        val random = Random(seed)
        return FloatArray(count) {
            val u1 = random.nextDouble().coerceAtLeast(1e-12)
            val u2 = random.nextDouble()
            (sigma * sqrt(-2 * ln(u1)) * kotlin.math.cos(2 * PI * u2)).toFloat()
        }
    }

    fun power(x: FloatArray, range: IntRange = x.indices): Double =
        range.sumOf { x[it].toDouble() * x[it] } / range.count()

    /** Adds white noise to [clean] so that speech-active power / noise power = [snrDb]. */
    fun withNoise(clean: FloatArray, snrDb: Double, seed: Int = 42): FloatArray {
        val active = clean.filter { it != 0f }
        val speechPower = active.sumOf { it.toDouble() * it } / active.size
        val sigma = sqrt(speechPower / 10.0.pow(snrDb / 10))
        val noise = whiteNoise(clean.size, sigma, seed)
        return FloatArray(clean.size) { clean[it] + noise[it] }
    }

    fun db(ratio: Double): Double = 10 * log10(ratio)
}
