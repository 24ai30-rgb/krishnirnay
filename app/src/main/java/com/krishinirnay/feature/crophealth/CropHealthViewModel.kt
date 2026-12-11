package com.krishinirnay.feature.crophealth

import android.net.Uri
import androidx.lifecycle.ViewModel
import com.krishinirnay.core.data.network.CropHealthScanException
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.repository.CropHealthRepository
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.network.ImageCompressor
import com.krishinirnay.core.network.PhotoRejectedException
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class CropHealthViewModel @Inject constructor(
    private val cropHealthRepository: CropHealthRepository,
    private val fieldStateRepository: FieldStateRepository,
    private val imageCompressor: ImageCompressor,
    private val profileRepository: ProfileRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CropHealthUiState()
    )

    val uiState: StateFlow<CropHealthUiState> =
        _uiState.asStateFlow()

    private var cropChosenByFarmer = false
    private var scanJob: Job? = null

    init {
        // Start on the farmer's own crop; their choice on this screen wins after that.
        viewModelScope.launch {
            profileRepository.profile.collect { profile ->
                if (!cropChosenByFarmer) _uiState.update { it.copy(crop = ScanCrop.from(profile.primaryCrop)) }
            }
        }
    }

    /** Changing the crop re-checks the photo already on screen: the old answer was about another crop. */
    fun onCropSelected(crop: ScanCrop) {
        cropChosenByFarmer = true
        if (crop == _uiState.value.crop) return
        _uiState.update { it.copy(crop = crop) }
        _uiState.value.previewUri?.let(::onImageSelected)
    }

    fun onImageSelected(uri: Uri) {
        val crop = _uiState.value.crop
        if (crop == null) {
            // Keep the photo: onCropSelected checks it once the crop is known.
            _uiState.update { it.copy(previewUri = uri, result = null) }
            return
        }

        // ---------------------------------------------------------
        // SHOW SELECTED IMAGE
        // ---------------------------------------------------------

        _uiState.update {
            it.copy(
                previewUri = uri,
                result = null,
                rejection = null,
                errorMessage = null,
                technicalErrorDetail = null,
                isScanning = true,
            )
        }

        // ---------------------------------------------------------
        // COMPRESS IMAGE
        // ---------------------------------------------------------

        scanJob?.cancel()
        scanJob = viewModelScope.launch {

            val imageBytes = try {

                withContext(Dispatchers.IO) {
                    imageCompressor.compress(uri)
                }

            } catch (error: Exception) {

                android.util.Log.e(
                    "KRISHI_DISEASE",
                    "Image compression failed",
                    error,
                )

                null
            }
            ensureActive() // replaced by a newer scan: not a read failure

            // -----------------------------------------------------
            // IMAGE READ FAILED
            // -----------------------------------------------------

            if (imageBytes == null || imageBytes.isEmpty()) {

                _uiState.update {
                    it.copy(
                        isScanning = false,
                        errorMessage =
                            "Couldn't read that photo. " +
                                "Please select another leaf image.",
                    )
                }

                return@launch
            }

            android.util.Log.d(
                "KRISHI_DISEASE",
                "Image ready. Size=${imageBytes.size} bytes",
            )

            // -----------------------------------------------------
            // SEND TO FASTAPI
            // -----------------------------------------------------

            val scan = cropHealthRepository.scanImage(imageBytes, crop.serverName)
            ensureActive() // a newer scan replaced this one while it was running

            scan
                .onSuccess { result ->

                    android.util.Log.d(
                        "KRISHI_DISEASE",
                        "Disease scan SUCCESS: " +
                            "${result.displayName}",
                    )

                    // Save result to shared FieldState
                    fieldStateRepository.recordDiseaseResult(
                        result
                    )

                    _uiState.update {
                        it.copy(
                            isScanning = false,
                            result = result,
                            errorMessage = null,
                        )
                    }
                }

                .onFailure { throwable ->

                    android.util.Log.e(
                        "KRISHI_DISEASE",
                        "Disease scan FAILED: " +
                            throwable.message,
                        throwable,
                    )

                    _uiState.update {
                        it.copy(
                            isScanning = false,
                            rejection = (throwable as? PhotoRejectedException)?.reason,
                            errorMessage =
                                throwable.message
                                    ?: "Disease analysis failed. Please try again.",
                            technicalErrorDetail = (throwable as? CropHealthScanException)?.technicalDetail,
                        )
                    }
                }
        }
    }

    /** Re-runs the scan on the same photo the farmer already picked — offered next to the error card so a transient failure doesn't force reselecting the image. */
    fun retry() {
        _uiState.value.previewUri?.let(::onImageSelected)
    }
}