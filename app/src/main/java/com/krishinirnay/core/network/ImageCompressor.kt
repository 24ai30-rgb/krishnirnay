package com.krishinirnay.core.network

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.krishinirnay.core.photo.PhotoQuality
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Makes a photo small and upright before upload, and refuses one that is too dark, blurred or small (see
 * [PhotoQuality]) by throwing [PhotoRejectedException]. Null when the file is not a readable picture.
 *
 * The photo is never opened at full size: a 48-megapixel one needs 190 MB, more than a 2 GB phone can spare.
 */
@Singleton
class ImageCompressor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun compress(uri: Uri, maxDimensionPx: Int = 1024, quality: Int = 80, checkQuality: Boolean = true): ByteArray? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(uri) { BitmapFactory.decodeStream(it, null, size) }
        if (size.outWidth <= 0 || size.outHeight <= 0) return null

        val rough = BitmapFactory.Options().apply { inSampleSize = sampleSize(max(size.outWidth, size.outHeight), maxDimensionPx) }
        val decoded = open(uri) { BitmapFactory.decodeStream(it, null, rough) } ?: return null
        val bitmap = decoded.scaledTo(maxDimensionPx).turned(degrees(uri))
        if (checkQuality) check(bitmap, shortSide = min(size.outWidth, size.outHeight))?.let { throw PhotoRejectedException(it) }
        return ByteArrayOutputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
            output.toByteArray()
        }
    }

    private fun check(bitmap: Bitmap, shortSide: Int): PhotoRejection? {
        val small = bitmap.scaledTo(PhotoQuality.LONG_SIDE)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        val gray = IntArray(pixels.size) { i ->
            val p = pixels[i]
            (299 * (p shr 16 and 255) + 587 * (p shr 8 and 255) + 114 * (p and 255)) / 1000
        }
        return PhotoQuality.check(gray, small.width, small.height, shortSide)
    }

    private fun Bitmap.scaledTo(longSide: Int): Bitmap {
        val scale = longSide.toFloat() / max(width, height)
        if (scale >= 1f) return this
        return Bitmap.createScaledBitmap(this, max(1, (width * scale).roundToInt()), max(1, (height * scale).roundToInt()), true)
    }

    private fun Bitmap.turned(degrees: Int): Bitmap =
        if (degrees == 0) this else Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(degrees.toFloat()) }, true)

    /** Phone cameras save the photo sideways and note the angle beside it. */
    private fun degrees(uri: Uri): Int = runCatching {
        when (open(uri) { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) }) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }.getOrDefault(0)

    private fun <T> open(uri: Uri, read: (java.io.InputStream) -> T): T? = context.contentResolver.openInputStream(uri)?.use(read)
}

/** How far a photo can be halved while it is read, so that its long side still has [atLeast] pixels. Never 0, which is where `inSampleSize` starts. */
internal fun sampleSize(longSide: Int, atLeast: Int): Int {
    var size = 1
    while (longSide / (size * 2) >= atLeast) size *= 2
    return size
}
