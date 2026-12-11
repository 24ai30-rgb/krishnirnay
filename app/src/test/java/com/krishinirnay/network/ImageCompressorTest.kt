package com.krishinirnay.network

import com.krishinirnay.core.network.sampleSize
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageCompressorTest {
    /** The size was once doubled from 0: every photo, small or large, ended in "divide by zero". */
    @Test
    fun `small photos are read as they are, large ones are halved until just above the wanted size`() {
        assertEquals(1, sampleSize(longSide = 256, atLeast = 1024))
        assertEquals(1, sampleSize(longSide = 2047, atLeast = 1024))
        assertEquals(2, sampleSize(longSide = 2048, atLeast = 1024))
        assertEquals(4, sampleSize(longSide = 8000, atLeast = 1024)) // 48 megapixels
    }
}
