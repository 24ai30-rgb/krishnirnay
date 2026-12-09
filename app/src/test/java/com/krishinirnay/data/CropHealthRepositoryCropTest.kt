package com.krishinirnay.data

import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.network.CropHealthRepositoryImpl
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.network.DiseaseApiService
import com.krishinirnay.core.network.dto.DiseaseResponseDto
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.RequestBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.Response

/** The farmer's crop must reach the server: it picks the soybean model vs the 23-class model. */
class CropHealthRepositoryCropTest {

    private fun sentCrop(crops: List<String>): String? {
        val profileRepository = mockk<ProfileRepository> {
            every { profile } returns MutableStateFlow(
                FarmerProfile(name = "R", phone = "9", location = "Pune", farmSizeAcres = 1f, crops = crops),
            )
        }
        val crop = slot<RequestBody?>()
        val api = mockk<DiseaseApiService> {
            coEvery { predictDisease(any(), captureNullable(crop)) } returns
                Response.success(DiseaseResponseDto("Soybean", "rust", 99f, "DISEASE DETECTED"))
        }
        runTest { CropHealthRepositoryImpl(api, profileRepository).scanImage(byteArrayOf(1, 2, 3)).getOrThrow() }
        return crop.captured?.let { Buffer().also(it::writeTo).readUtf8() }
    }

    @Test
    fun `sends the farmer's primary crop with the photo`() {
        assertEquals("Soybean", sentCrop(listOf("Soybean", "Wheat")))
    }

    @Test
    fun `sends no crop when the farmer has none set`() {
        assertNull(sentCrop(emptyList()))
        assertNull(sentCrop(listOf(" ")))
    }
}
