package com.krishinirnay.core.network

import com.krishinirnay.core.designsystem.strings.AppStrings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.Response

/** Why the server would not name a disease or pest for a photo. [code] is `detail.error` of its 422 reply. */
enum class PhotoRejection(private val code: String) {
    NOT_A_LEAF("not_a_leaf"),
    LOOKS_LIKE_PEST("looks_like_pest"),
    NOT_A_PLANT("not_a_plant"),
    UNCLEAR("unclear");

    fun text(s: AppStrings): String = when (this) {
        NOT_A_LEAF -> s.photoNotALeaf
        LOOKS_LIKE_PEST -> s.photoLooksLikePest
        NOT_A_PLANT -> s.photoNotAPlant
        UNCLEAR -> s.photoUnclear
    }

    companion object {
        fun from(errorBody: String?): PhotoRejection? {
            val code = runCatching {
                Json.parseToJsonElement(errorBody!!).jsonObject["detail"]!!.jsonObject["error"]!!.jsonPrimitive.content
            }.getOrNull()
            return entries.firstOrNull { it.code == code }
        }
    }
}

/** A photo with no honest answer. Never a result: nothing about it is stored or used for decisions. */
class PhotoRejectedException(val reason: PhotoRejection) : Exception(reason.name)
