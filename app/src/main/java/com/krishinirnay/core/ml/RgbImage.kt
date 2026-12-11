package com.krishinirnay.core.ml

import android.graphics.BitmapFactory
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** [pixels]: 0xRRGGBB row by row; a byte above it (alpha) is ignored. */
class RgbImage(val width: Int, val height: Int, val pixels: IntArray) {
    /** The smoothing filters of Python's Pillow, which the models were trained and tested with. */
    enum class Filter(val reach: Double) { BILINEAR(1.0), BICUBIC(2.0) }

    /**
     * The same pixels as Pillow's `image.resize`. Android's own scaling skips pixels when it shrinks a photo, and the
     * models would see a rougher leaf than the one their accuracy was measured on.
     */
    fun resized(newWidth: Int, newHeight: Int, filter: Filter): RgbImage {
        val wide = IntArray(newWidth * height)
        weights(width, newWidth, filter).forEachIndexed { x, (first, w) ->
            for (y in 0 until height) wide[y * newWidth + x] = mix(w) { pixels[y * width + first + it] }
        }
        val out = IntArray(newWidth * newHeight)
        weights(height, newHeight, filter).forEachIndexed { y, (first, w) ->
            for (x in 0 until newWidth) out[y * newWidth + x] = mix(w) { wide[(first + it) * newWidth + x] }
        }
        return RgbImage(newWidth, newHeight, out)
    }

    /** Colours first (all red, all green, all blue), 0..1. */
    fun planes(): FloatArray {
        val n = pixels.size
        val out = FloatArray(3 * n)
        for (i in 0 until n) for (c in 0..2) out[c * n + i] = (pixels[i] shr (16 - 8 * c) and 255) / 255f
        return out
    }

    /** Pixels first (red, green, blue of each), 0..1. */
    fun interleaved(): FloatArray = FloatArray(3 * pixels.size) { i -> (pixels[i / 3] shr (16 - 8 * (i % 3)) and 255) / 255f }

    companion object {
        fun decode(jpeg: ByteArray): RgbImage? {
            val bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return null
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            return RgbImage(bitmap.width, bitmap.height, pixels).also { bitmap.recycle() }
        }

        /** For every new pixel: the first old pixel it takes from, and how much of that one and the next ones. */
        private fun weights(from: Int, to: Int, filter: Filter): List<Pair<Int, DoubleArray>> {
            val scale = from.toDouble() / to
            val stretch = max(scale, 1.0)
            val reach = filter.reach * stretch
            return List(to) { i ->
                val center = (i + 0.5) * scale
                val first = max((center - reach + 0.5).toInt(), 0)
                val end = min((center + reach + 0.5).toInt(), from)
                val raw = DoubleArray(end - first) { weight((it + first - center + 0.5) / stretch, filter) }
                val sum = raw.sum()
                first to DoubleArray(raw.size) { raw[it] / sum }
            }
        }

        private fun weight(distance: Double, filter: Filter): Double {
            val x = abs(distance)
            return when (filter) {
                Filter.BILINEAR -> if (x < 1) 1 - x else 0.0
                Filter.BICUBIC -> when {
                    x < 1 -> (1.5 * x - 2.5) * x * x + 1
                    x < 2 -> -0.5 * (((x - 5) * x + 8) * x - 4)
                    else -> 0.0
                }
            }
        }

        private inline fun mix(weights: DoubleArray, pixel: (Int) -> Int): Int {
            var r = 0.5
            var g = 0.5
            var b = 0.5
            for (i in weights.indices) {
                val p = pixel(i)
                r += weights[i] * (p shr 16 and 255)
                g += weights[i] * (p shr 8 and 255)
                b += weights[i] * (p and 255)
            }
            return (r.toInt().coerceIn(0, 255) shl 16) or (g.toInt().coerceIn(0, 255) shl 8) or b.toInt().coerceIn(0, 255)
        }
    }
}
