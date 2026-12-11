package com.krishinirnay.feature.crophealth

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.network.CropHealthScanException
import com.krishinirnay.core.data.repository.CropHealthRepository
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.network.ImageCompressor
import com.krishinirnay.core.network.PhotoRejectedException
import com.krishinirnay.core.network.PhotoRejection
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Model version of a made-up answer in Mock Mode; the screen puts the Demo badge on it. */
const val DEMO_MODEL = "demo"

@HiltViewModel
class CropHealthViewModel @Inject constructor(
    private val cropHealthRepository: CropHealthRepository,
    private val fieldStateRepository: FieldStateRepository,
    private val imageCompressor: ImageCompressor,
    private val profileRepository: ProfileRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CropHealthUiState())
    val uiState: StateFlow<CropHealthUiState> = _uiState.asStateFlow()

    private var cropChosenByFarmer = false
    private var scanJob: Job? = null

    init {
        // Start on the farmer's own crop; their choice on this screen wins after that.
        viewModelScope.launch {
            profileRepository.profile.collect { profile ->
                if (!cropChosenByFarmer) {
                    val crop = ScanCrop.from(profile.primaryCrop)
                    _uiState.update { it.copy(crop = crop, uncoveredCrop = profile.primaryCrop?.takeIf { typed -> crop == null && typed.isNotBlank() }) }
                }
            }
        }
        viewModelScope.launch { settingsRepository.appMode.collect { mode -> _uiState.update { it.copy(demoMode = mode == AppMode.MOCK) } } }
    }

    /** Changing the crop re-checks the photo already on screen: the old answer was about another crop. */
    fun onCropSelected(crop: ScanCrop) {
        cropChosenByFarmer = true
        if (crop == _uiState.value.crop) return
        _uiState.update { it.copy(crop = crop, uncoveredCrop = null) }
        _uiState.value.previewUri?.let(::onImageSelected)
    }

    /** "Other crop": nothing to scan, the screen shows who can help instead. */
    fun onOtherCrop() {
        cropChosenByFarmer = true
        scanJob?.cancel()
        _uiState.update { it.copy(crop = null, uncoveredCrop = "", previewUri = null, result = null, rejection = null, error = null, isScanning = false) }
    }

    fun onImageSelected(uri: Uri) {
        val crop = _uiState.value.crop
        // No crop yet: keep the photo, onCropSelected checks it once the crop is known.
        _uiState.update { it.copy(previewUri = uri, result = null, rejection = null, error = null, technicalDetail = null, isScanning = crop != null) }
        if (crop == null) return

        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            try {
                val photo = withContext(Dispatchers.IO) { imageCompressor.compress(uri) }
                ensureActive() // replaced by a newer scan: not a read failure
                if (photo == null || photo.isEmpty()) {
                    _uiState.update { it.copy(isScanning = false, error = ScanError.UNREADABLE) }
                    return@launch
                }
                val scan = cropHealthRepository.scanImage(photo, crop.serverName)
                ensureActive()
                show(scan.getOrThrow())
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (refused: PhotoRejectedException) {
                _uiState.update { it.copy(isScanning = false, rejection = refused) }
            } catch (error: Exception) {
                Log.e("KRISHI_DISEASE", "Disease scan failed", error)
                _uiState.update { it.copy(isScanning = false, error = ScanError.FAILED, technicalDetail = (error as? CropHealthScanException)?.run { technicalDetail ?: message }) }
            }
        }
    }

    private suspend fun show(result: DiseaseResult) {
        fieldStateRepository.recordDiseaseResult(result)
        _uiState.update { it.copy(isScanning = false, result = result) }
    }

    /** The same photo again, so a short network problem doesn't cost the farmer a new photo. */
    fun retry() {
        _uiState.value.previewUri?.let(::onImageSelected)
    }

    /** Mock Mode only: what both kinds of answer look like, without a server and without pretending to read a photo. */
    fun showDemo(sure: Boolean) {
        if (settingsRepository.appMode.value != AppMode.MOCK) return
        scanJob?.cancel()
        val crop = (_uiState.value.crop ?: ScanCrop.TOMATO).serverName
        val (first, second) = DEMO_DISEASES.getValue(crop)
        _uiState.update { it.copy(previewUri = null, result = null, rejection = null, error = null, isScanning = false) }
        if (sure) {
            viewModelScope.launch { show(DiseaseResult(first, "$crop — ${first.replace('_', ' ')}", 0.91f, RiskLevel.HIGH, DEMO_MODEL, Instant.now())) }
        } else {
            _uiState.update { it.copy(rejection = PhotoRejectedException(PhotoRejection.CLOSE_CALL, listOf("${crop}_$first", "${crop}_$second"))) }
        }
    }

    internal companion object {
        val DEMO_DISEASES = mapOf(
            "Soybean" to ("rust" to "bacterial_blight"),
            "Wheat" to ("stripe_rust" to "septoria"),
            "Tomato" to ("late_blight" to "early_blight"),
            "Potato" to ("late_blight" to "early_blight"),
            "Corn" to ("northern_leaf_blight" to "cercospora_leaf_spot_gray_leaf_spot"),
            "Pepper" to ("bacterial_spot" to "healthy"),
            "Apple" to ("apple_scab" to "black_rot"),
        )
    }
}
