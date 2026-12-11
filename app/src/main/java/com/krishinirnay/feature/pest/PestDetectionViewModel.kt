package com.krishinirnay.feature.pest

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.PestResult
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.PestRepository
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.network.ImageCompressor
import com.krishinirnay.core.network.PhotoRejectedException
import com.krishinirnay.core.network.PhotoRejection
import com.krishinirnay.core.network.dto.PestPredictionResponseDto
import com.krishinirnay.feature.crophealth.DEMO_MODEL
import com.krishinirnay.feature.crophealth.ScanError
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

data class PestDetectionUiState(
    val isScanning: Boolean = false,
    val photo: Uri? = null,
    val result: PestResult? = null,
    /** Set instead of a result when the photo shows no plant, or an insect the model is not sure about. */
    val rejection: PhotoRejectedException? = null,
    val error: ScanError? = null,
    val demoMode: Boolean = false,
)

@HiltViewModel
class PestDetectionViewModel @Inject constructor(
    private val pestRepository: PestRepository,
    private val fieldStateRepository: FieldStateRepository,
    private val imageCompressor: ImageCompressor,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PestDetectionUiState())
    val uiState: StateFlow<PestDetectionUiState> = _uiState.asStateFlow()
    private var scanJob: Job? = null

    init {
        viewModelScope.launch { settingsRepository.appMode.collect { mode -> _uiState.update { it.copy(demoMode = mode == AppMode.MOCK) } } }
    }

    fun onPhoto(uri: Uri) {
        scanJob?.cancel()
        _uiState.update { PestDetectionUiState(isScanning = true, photo = uri, demoMode = it.demoMode) }
        scanJob = viewModelScope.launch {
            try {
                val photo = withContext(Dispatchers.IO) { imageCompressor.compress(uri) }
                ensureActive()
                if (photo == null || photo.isEmpty()) {
                    _uiState.update { it.copy(isScanning = false, error = ScanError.UNREADABLE) }
                    return@launch
                }
                val scan = pestRepository.predictPest(photo)
                ensureActive()
                show(scan.getOrThrow().toPestResult())
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (refused: PhotoRejectedException) {
                _uiState.update { it.copy(isScanning = false, rejection = refused) }
            } catch (error: Exception) {
                Log.e("PEST_DETECTION", "Pest scan failed", error)
                _uiState.update { it.copy(isScanning = false, error = ScanError.FAILED) }
            }
        }
    }

    fun retry() {
        _uiState.value.photo?.let(::onPhoto)
    }

    private suspend fun show(result: PestResult) {
        fieldStateRepository.recordPestResult(result)
        _uiState.update { it.copy(isScanning = false, result = result) }
    }

    /** Mock Mode only, see CropHealthViewModel.showDemo. */
    fun showDemo(sure: Boolean) {
        if (settingsRepository.appMode.value != AppMode.MOCK) return
        scanJob?.cancel()
        _uiState.update { PestDetectionUiState(demoMode = it.demoMode) }
        if (sure) {
            viewModelScope.launch { show(PestResult(true, "aphids", 0.88f, RiskLevel.HIGH, DEMO_MODEL, Instant.now())) }
        } else {
            _uiState.update { it.copy(rejection = PhotoRejectedException(PhotoRejection.UNKNOWN_PEST)) }
        }
    }
}

/** The server names a pest only when it is at least 50 % sure; the risk follows from that certainty. */
internal fun PestPredictionResponseDto.toPestResult(): PestResult {
    val confidence = top_detection?.confidence ?: 0f
    return PestResult(
        detected = detected,
        label = top_detection?.class_name,
        confidence = confidence,
        riskLevel = when {
            !detected -> RiskLevel.LOW
            confidence >= 0.7f -> RiskLevel.HIGH
            else -> RiskLevel.MEDIUM
        },
        modelVersion = model_version,
        scannedAt = Instant.now(),
    )
}
