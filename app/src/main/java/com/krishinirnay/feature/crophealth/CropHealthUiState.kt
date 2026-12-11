package com.krishinirnay.feature.crophealth

import android.net.Uri
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.network.PhotoRejectedException

enum class ScanError { UNREADABLE, FAILED }

data class CropHealthUiState(
    val isScanning: Boolean = false,
    /** Crop in the photo. Null until chosen when no disease model covers the profile's crop. */
    val crop: ScanCrop? = null,
    /** The farmer's own crop when no disease model covers it: they are sent to an expert, never given a guess. */
    val uncoveredCrop: String? = null,
    val previewUri: Uri? = null,
    val result: DiseaseResult? = null,
    /** Set instead of a result when the photo shows no leaf, or nothing the model is sure about. */
    val rejection: PhotoRejectedException? = null,
    val error: ScanError? = null,
    /** Raw cause for a developer, shown only behind "Details". */
    val technicalDetail: String? = null,
    val demoMode: Boolean = false,
)
