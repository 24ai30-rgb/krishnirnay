package com.krishinirnay.core.data.repository

import com.krishinirnay.core.data.model.DiseaseResult

interface CropHealthRepository {
    /** [crop] is the crop in the photo, as the server names it: it decides which disease model answers. */
    suspend fun scanImage(imageBytes: ByteArray, crop: String): Result<DiseaseResult>
}
