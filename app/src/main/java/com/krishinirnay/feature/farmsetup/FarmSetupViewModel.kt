package com.krishinirnay.feature.farmsetup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.local.FarmSettings
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.model.FarmLocation
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.model.IrrigationMethod
import com.krishinirnay.core.data.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FarmSetupUiState(
    val profile: FarmerProfile = FarmerProfile(name = "", phone = "", location = "", farmSizeAcres = 0f, crops = emptyList()),
    val settings: FarmSettings = FarmSettings(),
    /** False until the saved values have been read, so the form is never filled from placeholders. */
    val loaded: Boolean = false,
    val justSaved: Boolean = false,
)

/**
 * Reads/writes the same [ProfileRepository] the Profile screen and every
 * Decision Engine call site read — a farmer editing Farm Setup immediately
 * changes what Dashboard/Advisory/the risk model see, no separate draft state.
 */
@HiltViewModel
class FarmSetupViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val farm: FarmStores,
) : ViewModel() {

    private val justSaved = MutableStateFlow(false)

    private val savedSettings = flow { emit(farm.settings.read()) }

    val uiState: StateFlow<FarmSetupUiState> = combine(profileRepository.profile, savedSettings, justSaved) { profile, settings, saved ->
        FarmSetupUiState(profile = profile, settings = settings, loaded = true, justSaved = saved)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FarmSetupUiState())

    fun save(
        state: String,
        district: String,
        taluka: String,
        village: String,
        farmSizeAcres: Float,
        soilType: String,
        crop: String,
        cropVariety: String,
        irrigationMethod: IrrigationMethod,
        latitude: Double? = null,
        longitude: Double? = null,
        cropStage: String,
        sowingDate: Instant?,
        pumpHp: Float?,
        flowLitresPerHour: Float?,
        irrigationEveryDays: Int?,
        hoursPerIrrigation: Float?,
        tariffRsPerKwh: Float?,
    ) {
        viewModelScope.launch {
            val current = profileRepository.profile.value
            profileRepository.updateProfile(
                current.copy(
                    farmLocation = FarmLocation(
                        state = state,
                        district = district,
                        taluka = taluka,
                        village = village,
                        latitude = latitude,
                        longitude = longitude,
                    ),
                    farmSizeAcres = farmSizeAcres,
                    soilType = soilType,
                    crops = if (crop.isBlank()) current.crops else listOf(crop),
                    cropVariety = cropVariety,
                    irrigationMethod = irrigationMethod,
                    seedlingStage = cropStage,
                    sowingDate = sowingDate,
                ),
            )
            farm.settings.update {
                val next = it.copy(
                    pumpHp = pumpHp,
                    flowLitresPerHour = flowLitresPerHour,
                    irrigationEveryDays = irrigationEveryDays,
                    hoursPerIrrigation = hoursPerIrrigation,
                    tariffRsPerKwh = tariffRsPerKwh,
                )
                // Savings count from the first day these values were known, so a later correction keeps the history.
                if (next.savedAtMillis == null && irrigationEveryDays != null && hoursPerIrrigation != null) {
                    next.copy(savedAtMillis = Instant.now().toEpochMilli())
                } else {
                    next
                }
            }
            justSaved.value = true
        }
    }
}
