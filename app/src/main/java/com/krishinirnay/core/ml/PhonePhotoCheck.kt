package com.krishinirnay.core.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import android.content.Context
import com.krishinirnay.core.ml.RgbImage.Filter
import com.krishinirnay.core.network.DiseaseApiService
import com.krishinirnay.core.network.PestApiService
import com.krishinirnay.core.network.PhotoRejectedException
import com.krishinirnay.core.network.PhotoRejection
import com.krishinirnay.core.network.dto.BoundingBoxDto
import com.krishinirnay.core.network.dto.DiseaseResponseDto
import com.krishinirnay.core.network.dto.PestDetectionDto
import com.krishinirnay.core.network.dto.PestPredictionResponseDto
import com.krishinirnay.core.network.dto.TopDiseasePrediction
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.nio.FloatBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okio.Buffer
import retrofit2.Response

/**
 * Leaf and pest photos without a server: the server's own models (`server/training/export_phone_models.py`) and its
 * own rules, in the same order and with the same limits as `photo_gate.py`, `disease_model.py` and `pest_model.py`.
 * Change them there and here together. It answers the server's interfaces, see `NetworkModule`.
 */
@Singleton
class PhonePhotoCheck internal constructor(
    private val model: (String) -> ByteArray,
    private val decode: (ByteArray) -> RgbImage?,
) : DiseaseApiService, PestApiService {

    @Inject
    constructor(@ApplicationContext context: Context) :
        this({ name -> context.assets.open("models/$name.onnx").use { it.readBytes() } }, RgbImage::decode)

    /** One photo at a time, and no model stays in memory: a 2 GB phone has no room for all of them. */
    private val turn = Mutex()

    override suspend fun predictDisease(image: MultipartBody.Part, crop: RequestBody): Response<DiseaseResponseDto> =
        answer { disease(photo(image), crop.bytes().decodeToString()) }

    override suspend fun predictPest(file: MultipartBody.Part): Response<PestPredictionResponseDto> = answer { pest(photo(file)) }

    private suspend fun <T> answer(work: () -> T): Response<T> = turn.withLock { withContext(Dispatchers.Default) { Response.success(work()) } }

    private fun photo(part: MultipartBody.Part) = decode(part.body.bytes()) ?: throw IOException("not a readable picture")

    private fun RequestBody.bytes() = Buffer().also(::writeTo).readByteArray()

    internal fun disease(photo: RgbImage, crop: String): DiseaseResponseDto {
        val wanted = crop.lowercase()
        val ownModel = OWN_MODEL.indexOf(wanted)
        val names = if (ownModel >= 0) OWN_CLASSES[ownModel] else GENERAL_CLASSES
        if (names.none { it.belongsTo(wanted) }) throw PhotoRejectedException(PhotoRejection.CROP_NOT_COVERED)
        requireLeaf(look(photo), wanted)

        val small = photo.resized(SIDE, SIDE, Filter.BICUBIC)
        val side = SIDE.toLong()
        return if (ownModel >= 0) {
            diseaseOf(run("crop_disease_v1", small.interleaved(), 1, side, side, 3)[ownModel], names, wanted, "$wanted-disease-v1")
        } else {
            diseaseOf(run("disease_v2", small.planes(), 1, 3, side, side)[0], names, wanted, "disease-v2")
        }
    }

    internal fun pest(photo: RgbImage): PestPredictionResponseDto {
        val seen = look(photo)
        if (seen.getValue("not_plant") >= 0.5f) throw PhotoRejectedException(PhotoRejection.NOT_A_PLANT)
        val insect = seen.getValue("pest")
        // The detector "finds" a pest on most clean leaves: only asked when there is an insect to find.
        if (insect < MIN_PEST) return pestsOf(emptyList())

        val scale = min(PEST_SIDE.toDouble() / photo.height, PEST_SIDE.toDouble() / photo.width)
        val inner = photo.resized(round(photo.width * scale).toInt(), round(photo.height * scale).toInt(), Filter.BICUBIC)
        val left = (PEST_SIDE - inner.width) / 2
        val top = (PEST_SIDE - inner.height) / 2
        val canvas = IntArray(PEST_SIDE * PEST_SIDE) { 0x727272 }
        for (y in 0 until inner.height) inner.pixels.copyInto(canvas, (y + top) * PEST_SIDE + left, y * inner.width, (y + 1) * inner.width)
        val raw = run("pest_v2", RgbImage(PEST_SIDE, PEST_SIDE, canvas).planes(), 1, 3, PEST_SIDE.toLong(), PEST_SIDE.toLong())[0]

        val found = boxes(raw).map { box ->
            fun x(v: Float) = ((v - left) / scale).toFloat().coerceIn(0f, photo.width.toFloat())
            fun y(v: Float) = ((v - top) / scale).toFloat().coerceIn(0f, photo.height.toFloat())
            box.copy(bounding_box = with(box.bounding_box) { BoundingBoxDto(x(x1), y(y1), x(x2), y(y2)) })
        }
        val best = found.firstOrNull()
        // An insect is there but it is none of the ten, or the model is guessing: "no pest" and a guess are both wrong.
        if (best != null && best.confidence < MIN_PEST_CONFIDENCE || best == null && insect >= SURE_INSECT) {
            throw PhotoRejectedException(PhotoRejection.UNKNOWN_PEST)
        }
        return pestsOf(found)
    }

    private fun look(photo: RgbImage): Map<String, Float> {
        val side = SIDE.toLong()
        return SEEN.zip(run("photo_gate", photo.resized(SIDE, SIDE, Filter.BILINEAR).planes(), 1, 3, side, side)[0].asIterable()).toMap()
    }

    private fun run(name: String, input: FloatArray, vararg shape: Long): List<FloatArray> {
        val runtime = OrtEnvironment.getEnvironment()
        return runtime.createSession(model(name)).use { session ->
            OnnxTensor.createTensor(runtime, FloatBuffer.wrap(input), shape).use { tensor ->
                session.run(mapOf(session.inputNames.first() to tensor)).use { outputs ->
                    outputs.map { (_, value) -> (value as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) } }
                }
            }
        }
    }

    internal companion object {
        private const val SIDE = 224
        private const val PEST_SIDE = 640

        private val GATE_CROPS = listOf("apple", "corn", "pepper", "potato", "soybean", "tomato", "wheat")
        private val SEEN = GATE_CROPS + listOf("other_plant", "pest", "not_plant")
        private const val MIN_PLANT = 0.7f
        private const val MIN_OTHER_CROP = 0.8f
        private const val MIN_PEST = 0.1f

        private const val MIN_CONFIDENCE = 0.7f
        private const val MAX_POSSIBLE = 3
        val GENERAL_CLASSES = listOf(
            "Apple_apple_scab", "Apple_black_rot", "Apple_cedar_apple_rust", "Apple_healthy",
            "Corn_cercospora_leaf_spot_gray_leaf_spot", "Corn_common_rust", "Corn_healthy", "Corn_northern_leaf_blight",
            "Pepper_bacterial_spot", "Pepper_healthy",
            "Potato_early_blight", "Potato_healthy", "Potato_late_blight",
            "Tomato_bacterial_spot", "Tomato_early_blight", "Tomato_healthy", "Tomato_late_blight", "Tomato_leaf_mold",
            "Tomato_septoria_leaf_spot", "Tomato_spider_mites_two-spotted_spider_mite", "Tomato_target_spot",
            "Tomato_tomato_mosaic_virus", "Tomato_tomato_yellow_leaf_curl_virus",
        )

        /** In the order of the outputs of crop_disease_v1.onnx. */
        private val OWN_MODEL = listOf("soybean", "wheat")
        private val OWN_CLASSES = listOf(
            listOf("Soybean_bacterial_blight", "Soybean_frogeye_leaf_spot", "Soybean_healthy", "Soybean_rust"),
            listOf("Wheat_healthy", "Wheat_septoria", "Wheat_stripe_rust"),
        )

        private const val BOX_CONFIDENCE = 0.25f
        private const val MIN_PEST_CONFIDENCE = 0.5f
        private const val SURE_INSECT = 0.5f
        private const val MAX_OVERLAP = 0.7f
        private val PESTS = listOf(
            "aphids", "mirid_bug", "yellow_rice_borer", "wireworm", "corn_borer",
            "beet_army_worm", "flea_beetle", "tarnished_plant_bug", "english_grain_aphid", "army_worm",
        )

        private fun String.belongsTo(crop: String) = lowercase().startsWith("${crop}_")

        fun requireLeaf(seen: Map<String, Float>, crop: String) {
            fun p(name: String) = seen.getValue(name)
            if (GATE_CROPS.sumOf { p(it).toDouble() } + p("other_plant") >= MIN_PLANT) {
                val another = GATE_CROPS.filter { it != crop }.maxOf(::p)
                if (crop in GATE_CROPS && another >= MIN_OTHER_CROP) throw PhotoRejectedException(PhotoRejection.UNCLEAR)
                return
            }
            throw PhotoRejectedException(if (p("pest") > p("not_plant")) PhotoRejection.LOOKS_LIKE_PEST else PhotoRejection.NOT_A_LEAF)
        }

        /** Only [crop]'s diseases may be the answer; too unsure is said, not hidden behind a name. */
        fun diseaseOf(probabilities: FloatArray, names: List<String>, crop: String, version: String): DiseaseResponseDto {
            val ranked = names.indices.filter { names[it].belongsTo(crop) }.sortedByDescending { probabilities[it] }
            val best = ranked.first()
            if (probabilities[best] < MIN_CONFIDENCE) {
                // Naming every class that the crop has would say nothing.
                for (n in 2..min(MAX_POSSIBLE, ranked.size - 1)) {
                    val few = ranked.take(n)
                    if (few.sumOf { probabilities[it].toDouble() } >= MIN_CONFIDENCE) {
                        throw PhotoRejectedException(PhotoRejection.CLOSE_CALL, few.map { names[it] })
                    }
                }
                throw PhotoRejectedException(PhotoRejection.UNCLEAR)
            }
            val disease = names[best].substringAfter('_')
            return DiseaseResponseDto(
                crop = names[best].substringBefore('_'),
                prediction = disease,
                confidence = percent(probabilities[best]),
                status = if (disease == "healthy") "HEALTHY" else "DISEASE DETECTED",
                top_predictions = ranked.take(3).map { TopDiseasePrediction(names[it], percent(probabilities[it])) },
                model_version = version,
            )
        }

        private fun percent(p: Float) = (p * 10_000).roundToInt() / 100f

        /** [raw]: for every place in the photo the middle, size and one score per pest, as YOLOv8 writes it. Best first. */
        fun boxes(raw: FloatArray): List<PestDetectionDto> {
            val rows = 4 + PESTS.size
            val places = raw.size / rows
            fun value(row: Int, place: Int) = raw[row * places + place]
            val all = (0 until places).mapNotNull { place ->
                val pest = PESTS.indices.maxByOrNull { value(4 + it, place) }!!
                val score = value(4 + pest, place)
                if (score < BOX_CONFIDENCE) return@mapNotNull null
                val (x, y, w, h) = List(4) { value(it, place) }
                PestDetectionDto(pest, PESTS[pest], score, BoundingBoxDto(x - w / 2, y - h / 2, x + w / 2, y + h / 2))
            }.sortedByDescending { it.confidence }
            val kept = mutableListOf<PestDetectionDto>()
            // The same insect is found many times: only the surest box of each stays.
            for (box in all) if (kept.none { it.class_id == box.class_id && overlap(it.bounding_box, box.bounding_box) > MAX_OVERLAP }) kept += box
            return kept
        }

        private fun overlap(a: BoundingBoxDto, b: BoundingBoxDto): Float {
            val both = max(0f, min(a.x2, b.x2) - max(a.x1, b.x1)) * max(0f, min(a.y2, b.y2) - max(a.y1, b.y1))
            fun area(r: BoundingBoxDto) = (r.x2 - r.x1) * (r.y2 - r.y1)
            return both / (area(a) + area(b) - both + 1e-9f)
        }

        private fun pestsOf(found: List<PestDetectionDto>) = PestPredictionResponseDto(
            success = true, message = "Pest detection completed.", model = "YOLOv8", model_version = "pest-v2",
            detected = found.isNotEmpty(), count = found.size, top_detection = found.firstOrNull(), detections = found,
        )
    }
}
