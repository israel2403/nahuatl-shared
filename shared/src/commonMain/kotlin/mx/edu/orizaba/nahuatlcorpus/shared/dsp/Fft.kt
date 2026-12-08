package mx.edu.orizaba.nahuatlcorpus.shared.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * In-place iterative radix-2 complex FFT for a fixed power-of-two size.
 *
 * Twiddle factors and the bit-reversal table are computed once per instance, so one
 * instance should be reused for every frame of a signal. Not thread-safe.
 */
public class Fft(public val size: Int) {
    private val cosTable: DoubleArray
    private val sinTable: DoubleArray
    private val reversed: IntArray

    init {
        require(size >= 2 && size and (size - 1) == 0) { "FFT size must be a power of two ≥ 2, was $size" }
        cosTable = DoubleArray(size / 2) { cos(2.0 * PI * it / size) }
        sinTable = DoubleArray(size / 2) { sin(2.0 * PI * it / size) }
        val bits = size.countTrailingZeroBits()
        reversed = IntArray(size) { reverseBits(it, bits) }
    }

    /** Forward transform of [re] + i·[im], in place. */
    public fun forward(re: DoubleArray, im: DoubleArray): Unit = transform(re, im, inverse = false)

    /** Inverse transform of [re] + i·[im], in place, including the 1/N scaling. */
    public fun inverse(re: DoubleArray, im: DoubleArray) {
        transform(re, im, inverse = true)
        val scale = 1.0 / size
        for (i in 0 until size) {
            re[i] *= scale
            im[i] *= scale
        }
    }

    private fun transform(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        require(re.size == size && im.size == size) { "Buffers must have size $size" }
        for (i in 0 until size) {
            val j = reversed[i]
            if (j > i) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        val sign = if (inverse) 1.0 else -1.0
        var half = 1
        while (half < size) {
            val step = size / (half * 2)
            var start = 0
            while (start < size) {
                for (k in 0 until half) {
                    val wr = cosTable[k * step]
                    val wi = sign * sinTable[k * step]
                    val a = start + k
                    val b = a + half
                    val tr = wr * re[b] - wi * im[b]
                    val ti = wr * im[b] + wi * re[b]
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                }
                start += half * 2
            }
            half *= 2
        }
    }

    private companion object {
        fun reverseBits(value: Int, bits: Int): Int {
            var v = value
            var r = 0
            repeat(bits) {
                r = (r shl 1) or (v and 1)
                v = v shr 1
            }
            return r
        }
    }
}
