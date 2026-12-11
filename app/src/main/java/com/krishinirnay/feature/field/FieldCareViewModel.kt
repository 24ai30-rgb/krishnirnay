package com.krishinirnay.feature.field

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.crop.Crop
import com.krishinirnay.core.data.composite.FieldDecisionResolver
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.local.WateringRecord
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import com.krishinirnay.core.sensor.SensorProblem
import com.krishinirnay.core.waterbalance.MissingFact
import com.krishinirnay.core.waterbalance.SoilWater
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FieldCareUiState(
    val problems: List<SensorProblem> = emptyList(),
    /** True when there is no soil sensor value to use right now. */
    val noSensor: Boolean = false,
    val estimatedPct: Int? = null,
    val missing: MissingFact? = null,
    /** The crop is known to the app, only its water table is missing. */
    val cropKnown: Boolean = false,
    val wateredToday: Boolean = false,
)

/** Feeds the two cards that help when the sensor is broken or absent. */
@HiltViewModel
class FieldCareViewModel @Inject constructor(
    private val fieldStateRepository: FieldStateRepository,
    profileRepository: ProfileRepository,
    weatherRepository: WeatherRepository,
    private val resolver: FieldDecisionResolver,
    private val farm: FarmStores,
) : ViewModel() {

    val uiState: StateFlow<FieldCareUiState> = combine(
        fieldStateRepository.fieldState,
        profileRepository.profile,
        weatherRepository.weather,
        farm.waterings.flow,
    ) { field, profile, _, waterings ->
        val source = field.sensors.moistureSource
        val demo = field.dataSource == AppMode.MOCK
        FieldCareUiState(
            problems = field.sensorProblems,
            noSensor = source != MoistureSource.SENSOR,
            estimatedPct = field.sensors.soilMoisturePct.toInt().takeIf { source == MoistureSource.ESTIMATED },
            missing = if (source == MoistureSource.NONE) (resolver.estimateSoilWater(field.dataSource) as? SoilWater.Missing)?.what else null,
            cropKnown = Crop.from(profile.primaryCrop) != null,
            wateredToday = waterings.any { it.demo == demo && it.atMillis.toLocalDate() == LocalDate.now() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FieldCareUiState())

    fun wateredToday() {
        viewModelScope.launch {
            val demo = fieldStateRepository.fieldState.value.dataSource == AppMode.MOCK
            farm.waterings.update { (it + WateringRecord(Instant.now().toEpochMilli(), demo = demo)).takeLast(FarmStores.MAX_WATERINGS) }
            fieldStateRepository.refresh()
        }
    }
}

private fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
