package com.krishinirnay.feature.crophealth

import android.net.Uri
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.network.PhotoRejection

data class CropHealthUiState(
    val isOnline: Boolean = true,
    val isScanning: Boolean = false,
    /** Crop in the photo. Null until chosen when no disease model covers the profile's crop. */
    val crop: ScanCrop? = null,
    val previewUri: Uri? = null,
    val result: DiseaseResult? = null,
    val errorMessage: String? = null,
    /** Set instead of a result when the photo shows no leaf, or nothing the model is sure about. */
    val rejection: PhotoRejection? = null,
    /** Raw exception/IP detail for a developer-mode view only — never shown to a farmer directly. See CropHealthScanException. */
    val technicalErrorDetail: String? = null,
)
