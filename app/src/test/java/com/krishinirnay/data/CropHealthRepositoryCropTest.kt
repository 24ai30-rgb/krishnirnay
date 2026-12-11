package com.krishinirnay.data

import com.krishinirnay.core.data.network.CropHealthRepositoryImpl
import com.krishinirnay.core.network.DiseaseApiService
import com.krishinirnay.core.network.dto.DiseaseResponseDto
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import okhttp3.RequestBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response

class CropHealthRepositoryCropTest {

    @Test
    fun `sends the crop in the photo, which picks the server's disease model`() = runTest {
        val crop = slot<RequestBody>()
        val api = mockk<DiseaseApiService> {
            coEvery { predictDisease(any(), capture(crop)) } returns
                Response.success(DiseaseResponseDto("Tomato", "late_blight", 91f, "DISEASE DETECTED"))
        }
        CropHealthRepositoryImpl(api).scanImage(byteArrayOf(1, 2, 3), "Tomato").getOrThrow()
        assertEquals("Tomato", Buffer().also(crop.captured::writeTo).readUtf8())
    }
}
