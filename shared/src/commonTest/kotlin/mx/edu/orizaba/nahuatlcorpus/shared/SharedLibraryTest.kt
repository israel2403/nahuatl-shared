package mx.edu.orizaba.nahuatlcorpus.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class SharedLibraryTest {
    @Test
    fun contractVersionStartsAtOne() {
        assertEquals(1, SharedLibrary.CONTRACT_VERSION)
    }
}
