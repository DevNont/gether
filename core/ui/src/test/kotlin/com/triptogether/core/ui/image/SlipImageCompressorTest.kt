package com.triptogether.core.ui.image

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class SlipImageCompressorTest {
    @Test
    @DisplayName("An image already within twice the target edge is decoded at full size")
    fun smallImageIsNotSubsampled() {
        assertEquals(1, SlipImageCompressor.sampleSizeFor(800, 600))
        assertEquals(1, SlipImageCompressor.sampleSizeFor(3200, 2400))
    }

    @Test
    @DisplayName("A large image is subsampled by powers of two until it is within twice the target edge")
    fun largeImageIsSubsampled() {
        assertEquals(2, SlipImageCompressor.sampleSizeFor(4000, 3000))
        assertEquals(4, SlipImageCompressor.sampleSizeFor(8000, 6000))
        assertEquals(4, SlipImageCompressor.sampleSizeFor(12_000, 9000))
        assertEquals(16, SlipImageCompressor.sampleSizeFor(30_000, 20_000))
    }

    @Test
    @DisplayName("Portrait and landscape of the same photo subsample identically")
    fun orientationDoesNotMatter() {
        assertEquals(
            SlipImageCompressor.sampleSizeFor(4032, 3024),
            SlipImageCompressor.sampleSizeFor(3024, 4032),
        )
    }

    @Test
    @DisplayName("Subsampling always leaves at least the target edge of detail to scale down from")
    fun leavesEnoughDetail() {
        listOf(2000 to 1500, 4032 to 3024, 8000 to 6000).forEach { (w, h) ->
            val sampled = maxOf(w, h) / SlipImageCompressor.sampleSizeFor(w, h)
            assertTrue(sampled >= SlipImageCompressor.MAX_EDGE_PX, "$w x $h subsampled to $sampled")
        }
    }
}
