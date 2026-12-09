package com.krishinirnay.core.network

import com.krishinirnay.core.network.dto.IrrigationCommandDto
import com.krishinirnay.core.network.dto.IrrigationCommandRequestDto
import com.krishinirnay.core.network.dto.IrrigationStateDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface IrrigationApiService {

    @GET("v1/irrigation")
    suspend fun getState(): IrrigationStateDto

    /** 202 = queued for the ESP32; the ESP32's own confirmation shows up in [getState]. */
    @POST("v1/irrigation/commands")
    suspend fun sendCommand(@Body request: IrrigationCommandRequestDto): Response<IrrigationCommandDto>
}
