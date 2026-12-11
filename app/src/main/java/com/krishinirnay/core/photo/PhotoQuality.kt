package com.krishinirnay.core.photo

import com.krishinirnay.core.network.PhotoRejection

/**
 * Looks at a photo before it is sent anywhere, so a bad one costs no data and gets a tip at once.
 *
 * The limits were measured on 719 real leaf photos that were then darkened and blurred step by step:
 * see docs/dev-reports/MODEL_EVALUATION.md, "Where the photo limits come from".
 */
object PhotoQuality {
    /** [check] works on a small copy: the disease model itself only sees 224 x 224. */
    const val LONG_SIDE = 256
    const val MIN_SHORT_SIDE = 224
    const val MIN_BRIGHTNESS = 20f
    const val MIN_SHARPNESS = 4f

    /** [gray]: brightness 0-255, row by row, of the small copy. [shortSide]: of the photo itself. Null = good enough. */
    fun check(gray: IntArray, width: Int, height: Int, shortSide: Int): PhotoRejection? = when {
        shortSide < MIN_SHORT_SIDE || width < 3 || height < 3 -> PhotoRejection.TOO_SMALL
        gray.average() < MIN_BRIGHTNESS -> PhotoRejection.TOO_DARK
        sharpness(gray, width, height) < MIN_SHARPNESS -> PhotoRejection.BLURRY
        else -> null
    }

    /** Variance of the Laplacian: edges make it large, a blurred photo has none. */
    fun sharpness(gray: IntArray, width: Int, height: Int): Float {
        var sum = 0.0
        var squares = 0.0
        for (y in 1 until height - 1) for (x in 1 until width - 1) {
            val i = y * width + x
            val edge = (gray[i - 1] + gray[i + 1] + gray[i - width] + gray[i + width] - 4 * gray[i]).toDouble()
            sum += edge
            squares += edge * edge
        }
        val n = (width - 2) * (height - 2)
        return (squares / n - (sum / n) * (sum / n)).toFloat()
    }
}
