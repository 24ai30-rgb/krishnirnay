package com.krishinirnay.core.network

import java.io.IOException
import okhttp3.MultipartBody
import okhttp3.RequestBody

// The server when it can be reached, otherwise the phone itself. A refusal by the server is an answer and stays one.

fun DiseaseApiService.or(phone: DiseaseApiService): DiseaseApiService = object : DiseaseApiService {
    override suspend fun predictDisease(image: MultipartBody.Part, crop: RequestBody) =
        try { this@or.predictDisease(image, crop) } catch (_: IOException) { phone.predictDisease(image, crop) }
}

fun PestApiService.or(phone: PestApiService): PestApiService = object : PestApiService {
    override suspend fun predictPest(file: MultipartBody.Part) =
        try { this@or.predictPest(file) } catch (_: IOException) { phone.predictPest(file) }
}

fun WeatherApiService.or(phone: WeatherApiService): WeatherApiService = object : WeatherApiService {
    override suspend fun getWeather(state: String, district: String?, latitude: Double?, longitude: Double?) =
        try { this@or.getWeather(state, district, latitude, longitude) } catch (_: IOException) { phone.getWeather(state, district, latitude, longitude) }
}
