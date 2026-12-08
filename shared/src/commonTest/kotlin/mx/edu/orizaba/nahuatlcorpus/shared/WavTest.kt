package mx.edu.orizaba.nahuatlcorpus.shared

import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import kotlinx.io.readShortLe
import kotlinx.io.writeIntLe
import mx.edu.orizaba.nahuatlcorpus.shared.audio.*
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.*

class WavTest {
    private fun ByteArray.source() = Buffer().apply { write(this@source) }

    private fun fixture(rate: Int = 48_000, frames: ShortArray = shortArrayOf(-9, 10)): ByteArray {
        val sink = Buffer()
        val writer = assertIs<Outcome.Success<WavWriter>>(WavWriter.start(WavFormat(rate), sink) { header ->
            sink.skip(44)
            val samples = sink.readByteArray()
            sink.write(header)
            sink.write(samples)
            Outcome.Success(Unit)
        }).value
        val midpoint = frames.size / 2
        assertEquals(Outcome.Success(Unit), writer.appendFrames(frames.copyOfRange(0, midpoint)))
        assertEquals(Outcome.Success(Unit), writer.appendFrames(frames.copyOfRange(midpoint, frames.size)))
        assertEquals(Outcome.Success(Unit), writer.finish())
        assertEquals(Outcome.Success(Unit), writer.finish())
        assertEquals(Outcome.Failure(ErrorCode.AUDIO_CORRUPT), writer.appendFrames(shortArrayOf()))
        return sink.readByteArray()
    }

    @Test
    fun writesAndParsesAnyPcm16Frames() = runTest {
        checkAll(Arb.element(44_100, 48_000), Arb.list(Arb.int(-32768..32767), 0..200)) { rate, values ->
            val frames = values.map { it.toShort() }.toShortArray()
            val wav = fixture(rate, frames)
            WavParser.parse(wav.source()).getOrNull() shouldBe WavInfo(
                WavFormat(rate), 44, frames.size * 2L, frames.size * 1000L / rate,
            )
            val pcm = wav.source().apply { skip(44) }
            assertContentEquals(frames, ShortArray(frames.size) { pcm.readShortLe() })
        }
    }

    @Test
    fun reportsDurationAndSkipsPaddedChunks() {
        val wav = fixture(frames = ShortArray(48_000))
        assertEquals(1000L, WavParser.parse(wav.source()).getOrNull()?.durationMs)
        val chunked = Buffer().apply {
            write(wav, 0, 4)
            writeIntLe(wav.size - 8 + 10)
            write(wav, 8, 36)
            write("JUNK".encodeToByteArray())
            writeIntLe(1)
            writeShort(0)
            write(wav, 36, wav.size)
        }
        assertEquals(54L, WavParser.parse(chunked).getOrNull()?.dataOffset)
    }

    @Test
    fun unsupportedAndCorruptInputs() {
        val wav = fixture()
        val unsupported = Outcome.Failure(ErrorCode.AUDIO_FORMAT_UNSUPPORTED)
        val corrupt = Outcome.Failure(ErrorCode.AUDIO_CORRUPT)
        for ((offset, value) in listOf(0 to 0, 8 to 0, 20 to 3, 22 to 2, 24 to 0, 34 to 8)) {
            assertEquals(unsupported, WavParser.parse(wav.copyOf().apply { this[offset] = value.toByte() }.source()))
        }
        for (recording in listOf(wav.copyOf(10), wav.copyOf(wav.size - 1), wav + byteArrayOf(1),
            wav.copyOf().apply { this[40] = 3 }, wav.copyOf().apply { this[32] = 4 })) {
            assertEquals(corrupt, WavParser.parse(recording.source()))
        }
        assertEquals(unsupported, WavWriter.start(WavFormat(44_100, channels = 2), Buffer()) {
            Outcome.Success(Unit)
        })
    }

    @Test
    fun repairsIncorrectSizesAndDropsPartialFrame() {
        val original = fixture()
        val interrupted = original.copyOf(original.size - 1).apply {
            this[4] = 36
            this[40] = 0
        }
        val repaired = assertIs<Outcome.Success<Buffer>>(WavWriter.repairHeader(interrupted.source())).value
        assertContentEquals(fixture(frames = shortArrayOf(-9)), repaired.readByteArray())
        assertEquals(Outcome.Failure(ErrorCode.AUDIO_CORRUPT), WavWriter.repairHeader(Buffer()))
    }
}
