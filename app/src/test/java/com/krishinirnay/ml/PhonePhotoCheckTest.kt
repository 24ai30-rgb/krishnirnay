package com.krishinirnay.ml

import com.krishinirnay.core.ml.PhonePhotoCheck
import com.krishinirnay.core.ml.RgbImage
import com.krishinirnay.core.ml.RgbImage.Filter
import com.krishinirnay.core.network.PhotoRejectedException
import com.krishinirnay.core.network.PhotoRejection
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The models in the app, on the server's own test photos: the phone must answer what the server answers. */
class PhonePhotoCheckTest {
    private val check = PhonePhotoCheck({ File("src/main/assets/models/$it.onnx").readBytes() }, { null })

    /** Desktop Java can read a JPEG, but Android's class list does not name the reader, so it is called by name. */
    private fun photo(name: String): RgbImage {
        val picture = Class.forName("javax.imageio.ImageIO").getMethod("read", File::class.java).invoke(null, File("../server/tests/photos/$name.jpg"))
        val type = Class.forName("java.awt.image.BufferedImage")
        val w = type.getMethod("getWidth").invoke(picture) as Int
        val h = type.getMethod("getHeight").invoke(picture) as Int
        val int = Int::class.javaPrimitiveType
        val pixels = IntArray(w * h)
        type.getMethod("getRGB", int, int, int, int, IntArray::class.java, int, int).invoke(picture, 0, 0, w, h, pixels, 0, w)
        return RgbImage(w, h, pixels)
    }

    private fun refused(work: () -> Unit) = assertThrows(PhotoRejectedException::class.java, work)

    @Test
    fun `leaf photos get the server's disease, confidence and model`() {
        // What server/app/services/disease_ai/disease_model.py says about the same files.
        for ((name, disease, confidence, model) in listOf(
            listOf("tomato", "late_blight", 90.04f, "disease-v2"),
            listOf("soybean", "healthy", 96.56f, "soybean-disease-v1"),
            listOf("wheat", "septoria", 98.84f, "wheat-disease-v1"),
        )) {
            val answer = check.disease(photo(name as String), name.replaceFirstChar { it.uppercase() })
            assertEquals(disease, answer.prediction)
            assertEquals(name, answer.crop.lowercase())
            assertEquals(confidence as Float, answer.confidence, 1.5f)
            assertEquals(model, answer.model_version)
            assertEquals(if (disease == "healthy") "HEALTHY" else "DISEASE DETECTED", answer.status)
            assertTrue(answer.top_predictions.all { it.`class`.lowercase().startsWith(name) })
        }
    }

    @Test
    fun `a photo of another crop, of no leaf, or a crop without a model gets no disease name`() {
        assertEquals(PhotoRejection.UNCLEAR, refused { check.disease(photo("tomato"), "Potato") }.reason)
        val sky = RgbImage(300, 200, IntArray(300 * 200) { 0x3070D0 })
        assertEquals(PhotoRejection.NOT_A_LEAF, refused { check.disease(sky, "Tomato") }.reason)
        assertEquals(PhotoRejection.CROP_NOT_COVERED, refused { check.disease(photo("tomato"), "Mango") }.reason)
    }

    @Test
    fun `clean leaves have no pest, and the sky is not a plant`() {
        for (name in listOf("tomato", "soybean", "wheat")) assertFalse(name, check.pest(photo(name)).detected)
        assertEquals(PhotoRejection.NOT_A_PLANT, refused { check.pest(RgbImage(300, 200, IntArray(300 * 200) { 0x3070D0 })) }.reason)
    }

    @Test
    fun `the pest detector itself runs in the app's ONNX Runtime`() {
        val input = RgbImage(640, 640, photo("tomato").resized(640, 640, Filter.BICUBIC).pixels)
        val method = PhonePhotoCheck::class.java.declaredMethods.single { it.name == "run" }.apply { isAccessible = true }
        val raw = (method.invoke(check, "pest_v2", input.planes(), longArrayOf(1, 3, 640, 640)) as List<*>).single() as FloatArray
        assertEquals(14 * 8400, raw.size)
    }

    @Test
    fun `unsure between two diseases is said so, and never shown as one`() {
        val names = PhonePhotoCheck.GENERAL_CLASSES
        fun scores(vararg of: Pair<String, Float>) = FloatArray(names.size).also { for ((name, p) in of) it[names.indexOf(name)] = p }
        fun answer(p: FloatArray) = PhonePhotoCheck.diseaseOf(p, names, "tomato", "v")

        val two = refused { answer(scores("Tomato_early_blight" to 0.45f, "Tomato_late_blight" to 0.40f)) }
        assertEquals(PhotoRejection.CLOSE_CALL, two.reason)
        assertEquals(listOf("Tomato_early_blight", "Tomato_late_blight"), two.possible)
        assertEquals(PhotoRejection.UNCLEAR, refused { answer(scores("Tomato_early_blight" to 0.3f)) }.reason)
        // The surest class is another crop's: the farmer said tomato, so it may not answer.
        assertEquals(PhotoRejection.UNCLEAR, refused { answer(scores("Potato_late_blight" to 0.9f, "Tomato_late_blight" to 0.05f)) }.reason)
    }

    @Test
    fun `the same insect found twice is one box, two kinds stay two`() {
        val places = 5
        val raw = FloatArray(14 * places)
        fun box(place: Int, x: Float, pest: Int, score: Float) {
            listOf(x, 100f, 40f, 40f).forEachIndexed { row, v -> raw[row * places + place] = v }
            raw[(4 + pest) * places + place] = score
        }
        box(0, 100f, 0, 0.6f)
        box(1, 102f, 0, 0.9f) // the same aphid, seen better
        box(2, 300f, 0, 0.7f) // another aphid
        box(3, 101f, 9, 0.5f) // an army worm in the same place
        box(4, 500f, 9, 0.2f) // too weak
        val found = PhonePhotoCheck.boxes(raw)
        assertEquals(listOf("aphids" to 0.9f, "aphids" to 0.7f, "army_worm" to 0.5f), found.map { it.class_name to it.confidence })
        assertEquals(82f, found.first().bounding_box.x1, 1e-3f)
    }

    @Test
    fun `photos are made smaller exactly like on the server`() {
        val w = 500
        val image = RgbImage(w, 380, IntArray(w * 380) { i ->
            val x = i % w
            val y = i / w
            (x * 7 + y * 13) % 256 shl 16 or ((x * x + y * 3) % 256 shl 8) or x * y % 256
        })
        // Written by Pillow 12.3, see the class it imitates.
        fun same(filter: Filter, width: Int, height: Int, vararg expected: Int) {
            val small = image.resized(width, height, filter)
            listOf(0 to 0, width - 1 to 0, width - 1 to height - 1, 100 to 50, 17 to 201, 123 to 77).forEachIndexed { i, (x, y) ->
                val got = small.pixels[y * width + x]
                for (shift in listOf(16, 8, 0)) {
                    assertTrue("$filter $x,$y ${got.toString(16)}", abs((got shr shift and 255) - (expected[i] shr shift and 255)) <= 1)
                }
            }
        }
        same(Filter.BILINEAR, 224, 224, 0x0C0200, 0xA5C16C, 0xD83095, 0x729173, 0x62A68A, 0x2D9E7A)
        same(Filter.BICUBIC, 224, 224, 0x0A0200, 0xA5C768, 0xDA2B91, 0x729372, 0x63AB8B, 0x2C9F78)
        same(Filter.BICUBIC, 640, 486, 0x000000, 0xA4A800, 0xE519C6, 0x1D3AE2, 0x5684F1, 0xADB589)
    }
}
