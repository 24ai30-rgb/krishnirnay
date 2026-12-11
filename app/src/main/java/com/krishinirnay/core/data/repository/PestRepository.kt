package com.krishinirnay.core.data.repository

import com.krishinirnay.core.network.dto.PestPredictionResponseDto

interface PestRepository {

    suspend fun predictPest(
        imageBytes: ByteArray,
    ): Result<PestPredictionResponseDto>
}