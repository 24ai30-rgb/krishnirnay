package com.krishinirnay.photo

import com.krishinirnay.core.network.PhotoRejection
import com.krishinirnay.core.photo.PhotoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoQualityTest {
    private val w = 64
    private val h = 48

    private fun photo(value: (x: Int, y: Int) -> Int) = IntArray(w * h) { value(it % w, it / w) }

    private val leaf = photo { x, y -> if ((x / 4 + y / 4) % 2 == 0) 90 else 160 }

    @Test
    fun `a bright sharp photo passes`() = assertNull(PhotoQuality.check(leaf, w, h, shortSide = 1080))

    @Test
    fun `a night photo is too dark`() =
        assertEquals(PhotoRejection.TOO_DARK, PhotoQuality.check(photo { x, _ -> if (x % 8 < 4) 5 else 25 }, w, h, 1080))

    @Test
    fun `a smooth photo without edges is blurred`() =
        assertEquals(PhotoRejection.BLURRY, PhotoQuality.check(photo { x, y -> 80 + x + y }, w, h, 1080))

    @Test
    fun `a thumbnail is too small for the model`() {
        assertEquals(PhotoRejection.TOO_SMALL, PhotoQuality.check(leaf, w, h, PhotoQuality.MIN_SHORT_SIDE - 1))
        assertNull(PhotoQuality.check(leaf, w, h, PhotoQuality.MIN_SHORT_SIDE))
    }
}
