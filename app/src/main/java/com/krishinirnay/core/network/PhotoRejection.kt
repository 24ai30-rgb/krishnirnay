package com.krishinirnay.core.network

import com.krishinirnay.core.designsystem.strings.AppStrings
import com.krishinirnay.core.designsystem.strings.photoBlurry
import com.krishinirnay.core.designsystem.strings.photoCloseCall
import com.krishinirnay.core.designsystem.strings.photoCropNotCovered
import com.krishinirnay.core.designsystem.strings.photoTooDark
import com.krishinirnay.core.designsystem.strings.photoTooSmall
import com.krishinirnay.core.designsystem.strings.photoUnknownPest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Why no disease or pest is named for a photo. [code] is `detail.error` of the server's 422 reply; the first three
 * are found on the phone. [askExpert]: a better photo alone may not help, so NPSS and the helpline are offered.
 */
enum class PhotoRejection(private val code: String, val askExpert: Boolean) {
    TOO_DARK("too_dark", false),
    BLURRY("blurry", false),
    TOO_SMALL("too_small", false),
    NOT_A_LEAF("not_a_leaf", false),
    LOOKS_LIKE_PEST("looks_like_pest", false),
    NOT_A_PLANT("not_a_plant", false),
    UNCLEAR("unclear", true),
    CLOSE_CALL("close_call", true),
    CROP_NOT_COVERED("crop_not_covered", true),
    UNKNOWN_PEST("unknown_pest", true);

    fun text(s: AppStrings): String = when (this) {
        TOO_DARK -> s.photoTooDark
        BLURRY -> s.photoBlurry
        TOO_SMALL -> s.photoTooSmall
        NOT_A_LEAF -> s.photoNotALeaf
        LOOKS_LIKE_PEST -> s.photoLooksLikePest
        NOT_A_PLANT -> s.photoNotAPlant
        UNCLEAR -> s.photoUnclear
        CLOSE_CALL -> s.photoCloseCall
        CROP_NOT_COVERED -> s.photoCropNotCovered
        UNKNOWN_PEST -> s.photoUnknownPest
    }

    companion object {
        fun from(errorBody: String?): PhotoRejection? = PhotoRejectedException.from(errorBody)?.reason

        internal fun byCode(code: String) = entries.firstOrNull { it.code == code }
    }
}

/**
 * A photo with no honest answer. Never a result: nothing about it is stored or used for decisions.
 * [possible]: the two or three things it may be, only for [PhotoRejection.CLOSE_CALL].
 */
class PhotoRejectedException(val reason: PhotoRejection, val possible: List<String> = emptyList()) : Exception(reason.name) {
    companion object {
        fun from(errorBody: String?): PhotoRejectedException? = runCatching {
            val detail: JsonObject = Json.parseToJsonElement(errorBody!!).jsonObject["detail"]!!.jsonObject
            val reason = PhotoRejection.byCode(detail["error"]!!.jsonPrimitive.content)!!
            PhotoRejectedException(reason, detail["possible"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty())
        }.getOrNull()
    }
}
