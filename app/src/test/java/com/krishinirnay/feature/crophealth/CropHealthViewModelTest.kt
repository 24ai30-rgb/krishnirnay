package com.krishinirnay.feature.crophealth

import android.net.Uri
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.repository.CropHealthRepository
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.designsystem.strings.EnglishStrings
import com.krishinirnay.core.designsystem.strings.HindiStrings
import com.krishinirnay.core.designsystem.strings.MarathiStrings
import com.krishinirnay.core.designsystem.strings.diseaseName
import com.krishinirnay.core.network.ImageCompressor
import com.krishinirnay.core.network.PhotoRejectedException
import com.krishinirnay.core.network.PhotoRejection
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A tomato leaf must never be silently checked as the profile's crop (it came back "Soybean, healthy"). */
@OptIn(ExperimentalCoroutinesApi::class)
class CropHealthViewModelTest {

    private val profile = MutableStateFlow(profileWith("Soybean"))
    private val scannedAs = mutableListOf<String>()
    private val uri = mockk<Uri>()

    /** When set, scans for that crop wait until it completes. */
    private var slowCrop: Pair<String, CompletableDeferred<Unit>>? = null

    private var rejectWith: PhotoRejection? = null
    private var badPhoto: PhotoRejection? = null
    private val appMode = MutableStateFlow(AppMode.LIVE)
    private val fieldState = mockk<FieldStateRepository>(relaxed = true)

    private val repository = object : CropHealthRepository {
        override suspend fun scanImage(imageBytes: ByteArray, crop: String): Result<DiseaseResult> = runCatching {
            scannedAs += crop
            rejectWith?.let { throw PhotoRejectedException(it) }
            slowCrop?.let { (name, gate) -> if (name == crop) gate.await() }
            DiseaseResult("x", crop, 0.9f, RiskLevel.LOW, "v", Instant.EPOCH)
        }
    }

    private fun profileWith(vararg crops: String) =
        FarmerProfile(name = "R", phone = "9", location = "Pune", farmSizeAcres = 1f, crops = crops.toList())

    private fun viewModel() = CropHealthViewModel(
        repository,
        fieldState,
        mockk<ImageCompressor> { every { compress(any()) } answers { badPhoto?.let { throw PhotoRejectedException(it) } ?: byteArrayOf(1) } },
        mockk<ProfileRepository> { every { profile } returns this@CropHealthViewModelTest.profile },
        mockk<SettingsRepository> { every { appMode } returns this@CropHealthViewModelTest.appMode },
    )

    private fun CropHealthViewModel.awaitResult(crop: String) = runBlocking {
        withTimeout(5_000) { uiState.first { !it.isScanning && it.result?.displayName == crop } }
    }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `starts on the farmer's own crop, in any spelling`() {
        assertEquals(ScanCrop.SOYBEAN, viewModel().uiState.value.crop)
        profile.value = profileWith("Maize")
        assertEquals(ScanCrop.CORN, viewModel().uiState.value.crop)
        profile.value = profileWith("गेहूं") // gehu in Hindi
        assertEquals(ScanCrop.WHEAT, viewModel().uiState.value.crop)
    }

    @Test
    fun `a crop no model knows is not guessed, the farmer has to choose`() {
        profile.value = profileWith("Rice")
        val vm = viewModel()
        assertNull(vm.uiState.value.crop)
        vm.onImageSelected(uri)
        assertTrue(scannedAs.isEmpty())

        vm.onCropSelected(ScanCrop.POTATO)
        vm.awaitResult("Potato")
        assertEquals(listOf("Potato"), scannedAs)
    }

    @Test
    fun `changing the crop re-checks the same photo`() {
        val vm = viewModel()
        vm.onImageSelected(uri)
        vm.awaitResult("Soybean")
        vm.onCropSelected(ScanCrop.TOMATO)
        vm.awaitResult("Tomato")
        assertEquals(listOf("Soybean", "Tomato"), scannedAs)
    }

    @Test
    fun `a slow scan for the previous crop cannot overwrite the new one`() {
        val gate = CompletableDeferred<Unit>()
        slowCrop = "Soybean" to gate
        val vm = viewModel()
        vm.onImageSelected(uri)
        runBlocking { withTimeout(5_000) { while (scannedAs.isEmpty()) kotlinx.coroutines.delay(5) } }
        vm.onCropSelected(ScanCrop.TOMATO)
        vm.awaitResult("Tomato")
        gate.complete(Unit)
        runBlocking { kotlinx.coroutines.delay(100) }
        assertEquals("Tomato", vm.uiState.value.result?.displayName)
        assertNull(vm.uiState.value.error)
    }

    @Test
    fun `a photo without a leaf names no disease and is never recorded`() {
        rejectWith = PhotoRejection.NOT_A_LEAF
        val vm = viewModel()
        vm.onImageSelected(uri)
        val state = runBlocking { withTimeout(5_000) { vm.uiState.first { !it.isScanning && it.rejection != null } } }
        assertNull(state.result)
        coVerify(exactly = 0) { fieldState.recordDiseaseResult(any()) }
    }

    @Test
    fun `a dark or blurred photo gets a tip and is never sent`() {
        badPhoto = PhotoRejection.BLURRY
        val vm = viewModel()
        vm.onImageSelected(uri)
        val state = runBlocking { withTimeout(5_000) { vm.uiState.first { !it.isScanning && it.rejection != null } } }
        assertEquals(PhotoRejection.BLURRY, state.rejection?.reason)
        assertTrue(scannedAs.isEmpty())
    }

    @Test
    fun `a crop without a model is sent to an expert`() {
        profile.value = profileWith("Cotton")
        val vm = viewModel()
        assertEquals("Cotton", vm.uiState.value.uncoveredCrop)
        vm.onCropSelected(ScanCrop.TOMATO)
        assertNull(vm.uiState.value.uncoveredCrop)
        vm.onOtherCrop()
        assertNull(vm.uiState.value.crop)
        assertEquals("", vm.uiState.value.uncoveredCrop)
    }

    @Test
    fun `demo answers exist only in Mock Mode and only the sure one is recorded`() {
        val vm = viewModel()
        vm.showDemo(sure = true)
        assertNull(vm.uiState.value.result)

        appMode.value = AppMode.MOCK
        vm.showDemo(sure = false)
        assertEquals(PhotoRejection.CLOSE_CALL, vm.uiState.value.rejection?.reason)
        assertEquals(2, vm.uiState.value.rejection?.possible?.size)
        coVerify(exactly = 0) { fieldState.recordDiseaseResult(any()) }

        vm.showDemo(sure = true)
        assertEquals(DEMO_MODEL, vm.uiState.value.result?.modelVersion)
        coVerify(exactly = 1) { fieldState.recordDiseaseResult(any()) }
    }

    @Test
    fun `every demo disease has a name in all three languages`() {
        ScanCrop.entries.forEach { crop ->
            val (first, second) = CropHealthViewModel.DEMO_DISEASES.getValue(crop.serverName)
            listOf(first, second).forEach { assertTrue(it, EnglishStrings.diseaseName("${crop.serverName}_$it") != HindiStrings.diseaseName("${crop.serverName}_$it")) }
        }
    }

    @Test
    fun `the close call's possibilities are read from the reply`() {
        val refused = PhotoRejectedException.from("""{"detail":{"error":"close_call","message":"x","possible":["Wheat_septoria","Wheat_stripe_rust"]}}""")
        assertEquals(PhotoRejection.CLOSE_CALL, refused?.reason)
        assertEquals(listOf("Wheat_septoria", "Wheat_stripe_rust"), refused?.possible)
        assertEquals(PhotoRejection.UNKNOWN_PEST, PhotoRejection.from("""{"detail":{"error":"unknown_pest","message":"x"}}"""))
    }

    @Test
    fun `the server's reason is read from its reply`() {
        assertEquals(PhotoRejection.NOT_A_LEAF, PhotoRejection.from("""{"detail":{"error":"not_a_leaf","message":"x"}}"""))
        assertNull(PhotoRejection.from("""{"detail":[{"msg":"bad form"}]}"""))
        assertNull(PhotoRejection.from(null))
    }

    @Test
    fun `a later profile update does not undo the farmer's choice`() {
        val vm = viewModel()
        vm.onCropSelected(ScanCrop.TOMATO)
        profile.value = profileWith("Wheat")
        assertEquals(ScanCrop.TOMATO, vm.uiState.value.crop)
    }

    @Test
    fun `crop picker texts exist in all three languages`() {
        for (s in listOf(EnglishStrings, HindiStrings, MarathiStrings)) {
            assertTrue(s.scanWhichCrop.isNotBlank() && s.scanChooseCropFirst.isNotBlank() && s.scanCropHint.isNotBlank())
            ScanCrop.entries.forEach { assertTrue(it.label(s).isNotBlank()) }
            PhotoRejection.entries.forEach { assertTrue(it.text(s).isNotBlank()) }
        }
    }
}
