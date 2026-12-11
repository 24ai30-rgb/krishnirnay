package com.krishinirnay.core.data.network

import com.krishinirnay.core.data.repository.PestRepository
import com.krishinirnay.core.network.PestApiService
import com.krishinirnay.core.network.PhotoRejectedException
import com.krishinirnay.core.network.dto.PestPredictionResponseDto
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

@Singleton
class PestRepositoryImpl @Inject constructor(
    private val pestApiService: PestApiService,
) : PestRepository {

    override suspend fun predictPest(
        imageBytes: ByteArray,
    ): Result<PestPredictionResponseDto> = runCatching {

        val requestBody = imageBytes.toRequestBody("image/jpeg".toMediaType())

        val multipartFile =
            MultipartBody.Part.createFormData(
                name = "file",
                filename = "scan.jpg",
                body = requestBody,
            )

        val response =
            pestApiService.predictPest(
                file = multipartFile,
            )

        val body = response.body()

        if (response.isSuccessful && body != null) {
            body
        } else {
            PhotoRejectedException.from(response.errorBody()?.string())?.let { throw it }
            throw RuntimeException(
                "Pest prediction failed. HTTP ${response.code()}",
            )
        }
    }
}