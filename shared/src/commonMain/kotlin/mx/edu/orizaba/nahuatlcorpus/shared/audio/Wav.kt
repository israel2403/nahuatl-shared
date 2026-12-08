package mx.edu.orizaba.nahuatlcorpus.shared.audio

import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.Sink
import kotlinx.io.Source
import kotlinx.io.readByteArray
import kotlinx.io.readIntLe
import kotlinx.io.readShortLe
import kotlinx.io.writeIntLe
import kotlinx.io.writeShortLe
import mx.edu.orizaba.nahuatlcorpus.shared.domain.MAX_TAKE_BYTES
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.ErrorCode
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.Outcome

/**
 * PCM stream format.
 * @property sampleRate Sample frames per second.
 * @property channels Number of channels.
 * @property bitsPerSample Bits per channel sample.
 */
public data class WavFormat(val sampleRate: Int, val channels: Int = 1, val bitsPerSample: Int = 16)

/**
 * Validated WAV metadata.
 * @property format PCM format.
 * @property dataOffset PCM start relative to the start of the file.
 * @property dataSize PCM byte count.
 * @property durationMs Duration rounded down to whole milliseconds.
 */
public data class WavInfo(
    val format: WavFormat,
    val dataOffset: Long,
    val dataSize: Long,
    val durationMs: Long,
)

private const val RIFF = 0x52494646
private const val WAVE = 0x57415645
private const val FMT = 0x666D7420
private const val DATA = 0x64617461
private const val HEADER_SIZE = 44
private const val UINT_MAX = 0xFFFF_FFFFL

private val unsupported = Outcome.Failure(ErrorCode.AUDIO_FORMAT_UNSUPPORTED)
private val corrupt = Outcome.Failure(ErrorCode.AUDIO_CORRUPT)
private fun WavFormat.supported() = channels == 1 && bitsPerSample == 16 && sampleRate in listOf(44_100, 48_000)
private fun Source.uintLe() = readIntLe().toLong() and UINT_MAX

private inline fun <T> wavIo(action: () -> Outcome<T, ErrorCode>): Outcome<T, ErrorCode> = try {
    action()
} catch (_: IOException) {
    corrupt
} catch (_: IllegalStateException) {
    corrupt
}

/** Reads and validates RIFF/WAVE container structure without retaining PCM samples. */
public object WavParser {
    /**
     * Consumes one complete WAV stream without closing it. The duration limits are a separate
     * domain rule so short recordings can still be read and repaired.
     */
    public fun parse(source: Source): Outcome<WavInfo, ErrorCode> = wavIo { parseRiff(source) }

    private fun parseRiff(source: Source): Outcome<WavInfo, ErrorCode> {
        if (!source.request(12)) return corrupt
        if (source.readInt() != RIFF) return unsupported
        var remaining = source.uintLe() - 4
        if (source.readInt() != WAVE) return unsupported
        if (remaining < 0) return corrupt

        var offset = 12L
        var format: WavFormat? = null
        var info: WavInfo? = null
        while (remaining > 0) {
            if (remaining < 8 || !source.request(8)) return corrupt
            val chunk = source.readInt()
            val size = source.uintLe()
            val paddedSize = size + (size and 1)
            if (paddedSize > remaining - 8) return corrupt
            when (chunk) {
                FMT -> {
                    if (format != null || size < 16 || !source.request(16)) return corrupt
                    val fields = readFormat(source)
                    if (fields.encoding != 1 || !fields.format.supported()) return unsupported
                    if (fields.align != 2 || fields.byteRate != fields.format.sampleRate * 2L) return corrupt
                    format = fields.format
                    source.skip(paddedSize - 16)
                }
                DATA -> {
                    val pcm = format ?: return corrupt
                    if (info != null || size % 2 != 0L) return corrupt
                    info = WavInfo(pcm, offset + 8, size, size / 2 * 1000 / pcm.sampleRate)
                    source.skip(paddedSize)
                }
                else -> source.skip(paddedSize)
            }
            offset += paddedSize + 8
            remaining -= paddedSize + 8
        }
        if (!source.exhausted()) return corrupt
        return info?.let { Outcome.Success(it) } ?: corrupt
    }
}

private data class FormatFields(val encoding: Int, val format: WavFormat, val byteRate: Long, val align: Int)
private fun readFormat(source: Source): FormatFields {
    val encoding = source.readShortLe().toInt() and 0xFFFF
    val channels = source.readShortLe().toInt() and 0xFFFF
    val rate = source.readIntLe()
    val byteRate = source.uintLe()
    val align = source.readShortLe().toInt() and 0xFFFF
    val bits = source.readShortLe().toInt() and 0xFFFF
    return FormatFields(encoding, WavFormat(rate, channels, bits), byteRate, align)
}

private fun header(format: WavFormat, size: Long): ByteArray = Buffer().apply {
    writeInt(RIFF)
    writeIntLe((size + 36).toInt())
    writeInt(WAVE)
    writeInt(FMT)
    writeIntLe(16)
    writeShortLe(1)
    writeShortLe(1)
    writeIntLe(format.sampleRate)
    writeIntLe(format.sampleRate * 2)
    writeShortLe(2)
    writeShortLe(16)
    writeInt(DATA)
    writeIntLe(size.toInt())
}.readByteArray()

/** Streams mono PCM16 WAV to a caller-owned sink positioned at the start of the file. */
public class WavWriter private constructor(
    private val format: WavFormat,
    private val sink: Sink,
    private val patchHeader: (ByteArray) -> Outcome<Unit, ErrorCode>,
) {
    private var dataSize = 0L
    private var finished = false
    private var failed = false

    /** Writes signed mono PCM16 samples in little-endian order. */
    public fun appendFrames(frames: ShortArray): Outcome<Unit, ErrorCode> {
        if (finished || failed) return corrupt
        val size = frames.size * 2L
        if (size > UINT_MAX - 36 - dataSize) return Outcome.Failure(ErrorCode.REQUEST_TOO_LARGE)
        val result = wavIo {
            for (sample in frames) sink.writeShortLe(sample)
            dataSize += size
            Outcome.Success(Unit)
        }
        if (result is Outcome.Failure) failed = true
        return result
    }

    /** Flushes samples and replaces the placeholder header. Leaves the sink open. */
    public fun finish(): Outcome<Unit, ErrorCode> {
        if (failed) return corrupt
        if (finished) return Outcome.Success(Unit)
        val result = wavIo {
            sink.flush()
            patchHeader(header(format, dataSize))
        }
        if (result is Outcome.Success) finished = true
        return result
    }

    /** Writer factories and recovery for interrupted recordings. */
    public companion object {
        /**
         * Writes a placeholder header. Supply a file-backed random-access callback to replace
         * the first 44 bytes after the streaming sink has been flushed.
         */
        public fun start(
            format: WavFormat,
            sink: Sink,
            patchHeader: (ByteArray) -> Outcome<Unit, ErrorCode>,
        ): Outcome<WavWriter, ErrorCode> = wavIo {
            if (!format.supported()) return unsupported
            sink.write(header(format, 0))
            Outcome.Success(WavWriter(format, sink, patchHeader))
        }

        /**
         * Reconstructs a canonical writer-produced recording from remaining complete frames.
         * Consumes [source], drops a trailing partial frame, and limits output to [MAX_TAKE_BYTES].
         */
        public fun repairHeader(source: Source): Outcome<Buffer, ErrorCode> = wavIo {
            if (!source.request(HEADER_SIZE.toLong())) return corrupt
            if (source.readInt() != RIFF) return unsupported
            source.skip(4)
            if (source.readInt() != WAVE) return unsupported
            if (source.readInt() != FMT || source.readIntLe() != 16) return corrupt
            val fields = readFormat(source)
            if (fields.encoding != 1 || !fields.format.supported()) return unsupported
            if (fields.align != 2 || fields.byteRate != fields.format.sampleRate * 2L) return corrupt
            if (source.readInt() != DATA) return corrupt
            source.skip(4)

            val pcm = Buffer()
            val bytes = ByteArray(8192)
            while (!source.exhausted()) {
                val count = source.readAtMostTo(bytes)
                if (count < 0) break
                if (pcm.size + count > MAX_TAKE_BYTES.toLong() - HEADER_SIZE + 1) {
                    return Outcome.Failure(ErrorCode.REQUEST_TOO_LARGE)
                }
                pcm.write(bytes, 0, count)
            }
            val size = pcm.size and -2L
            Outcome.Success(Buffer().apply {
                write(header(fields.format, size))
                write(pcm, size)
            })
        }
    }
}
