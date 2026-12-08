package mx.edu.orizaba.nahuatlcorpus.shared.dsp

import io.kotest.matchers.longs.shouldBeLessThan
import kotlin.test.Test
import kotlin.time.measureTime

class SpeedTest {
    @Test
    fun thirtySecondTakeIsCleanedQuickly() {
        val take = Signals.withNoise(Signals.voiced(30.0), snrDb = 10.0)
        SpeechCleaner().clean(take, Signals.RATE) // warm-up
        val elapsed = measureTime { SpeechCleaner().clean(take, Signals.RATE, roomToneMs = 500) }
        println("spectral-v1 on a 30 s take: $elapsed")
        // Generous bound for CI machines; the target on phones (< 1 s) is checked on a device.
        elapsed.inWholeMilliseconds shouldBeLessThan 5_000L
    }
}
