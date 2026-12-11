package com.krishinirnay.feature.farmsetup

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.crop.Crop
import com.krishinirnay.core.crop.CropStage
import com.krishinirnay.core.crop.SoilType
import com.krishinirnay.core.data.model.IrrigationMethod
import com.krishinirnay.core.designsystem.components.ChoiceChips
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.strings.AppStrings
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.clearDate
import com.krishinirnay.core.designsystem.strings.cropNotKnown
import com.krishinirnay.core.designsystem.strings.cropStageQuestion
import com.krishinirnay.core.designsystem.strings.nameFor
import com.krishinirnay.core.designsystem.strings.pickDate
import com.krishinirnay.core.designsystem.strings.pumpFlowLabel
import com.krishinirnay.core.designsystem.strings.pumpHpLabel
import com.krishinirnay.core.designsystem.strings.pumpSection
import com.krishinirnay.core.designsystem.strings.pumpSectionHint
import com.krishinirnay.core.designsystem.strings.soilFeelHint
import com.krishinirnay.core.designsystem.strings.soilTypeQuestion
import com.krishinirnay.core.designsystem.strings.sowingDateLabel
import com.krishinirnay.core.designsystem.strings.tariffHint
import com.krishinirnay.core.designsystem.strings.tariffLabel
import com.krishinirnay.core.designsystem.strings.waterEveryLabel
import com.krishinirnay.core.designsystem.strings.waterHoursLabel
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Plain text for names of places and crops (a picker could never list them all), one-tap choices for soil and crop
 * stage, and the pump facts the savings tracker needs. Everything can stay empty.
 */
@Composable
fun FarmSetupScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FarmSetupViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current

    var state by remember { mutableStateOf("") }
    var district by remember { mutableStateOf("") }
    var taluka by remember { mutableStateOf("") }
    var village by remember { mutableStateOf("") }
    var latitudeText by remember { mutableStateOf("") }
    var longitudeText by remember { mutableStateOf("") }
    var acres by remember { mutableFloatStateOf(0f) }
    var acresText by remember { mutableStateOf("") }
    var soilType by remember { mutableStateOf("") }
    var crop by remember { mutableStateOf("") }
    var cropVariety by remember { mutableStateOf("") }
    var irrigationMethod by remember { mutableStateOf(IrrigationMethod.RAIN_FED) }
    var cropStage by remember { mutableStateOf("") }
    var sowingDate by remember { mutableStateOf<Instant?>(null) }
    var hp by remember { mutableStateOf("") }
    var flow by remember { mutableStateOf("") }
    var everyDays by remember { mutableStateOf("") }
    var hoursEach by remember { mutableStateOf("") }
    var tariff by remember { mutableStateOf("") }
    var seeded by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.loaded) {
        if (!seeded && uiState.loaded) {
            val profile = uiState.profile
            state = profile.farmLocation.state
            district = profile.farmLocation.district
            taluka = profile.farmLocation.taluka
            village = profile.farmLocation.village
            latitudeText = profile.farmLocation.latitude?.toString().orEmpty()
            longitudeText = profile.farmLocation.longitude?.toString().orEmpty()
            acres = profile.farmSizeAcres
            acresText = if (profile.farmSizeAcres == 0f) "" else formatAcres(profile.farmSizeAcres)
            soilType = profile.soilType
            crop = profile.primaryCrop.orEmpty()
            cropVariety = profile.cropVariety
            irrigationMethod = profile.irrigationMethod
            cropStage = profile.seedlingStage
            sowingDate = profile.sowingDate
            hp = uiState.settings.pumpHp.typed()
            flow = uiState.settings.flowLitresPerHour.typed()
            everyDays = uiState.settings.irrigationEveryDays?.toString().orEmpty()
            hoursEach = uiState.settings.hoursPerIrrigation.typed()
            tariff = uiState.settings.tariffRsPerKwh.typed()
            seeded = true
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = strings.farmSetupTitle, onBack = onBack) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(strings.farmSetupLocationSection, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                KnCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LabeledField(strings.farmSetupState, state) { state = it }
                        LabeledField(strings.farmSetupDistrict, district) { district = it }
                        LabeledField(strings.farmSetupTaluka, taluka) { taluka = it }
                        LabeledField(strings.farmSetupVillage, village) { village = it }
                    }
                }
            }
            item {
                Text(strings.farmSetupCoordinatesSection, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                KnCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = strings.farmSetupCoordinatesHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LabeledField(strings.farmSetupLatitude, latitudeText, keyboardType = KeyboardType.Decimal) { latitudeText = it }
                        LabeledField(strings.farmSetupLongitude, longitudeText, keyboardType = KeyboardType.Decimal) { longitudeText = it }
                    }
                }
            }
            item {
                KnCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LabeledField(strings.farmSetupAcres, acresText, keyboardType = KeyboardType.Number) {
                            acresText = it
                            acres = it.toFloatOrNull() ?: acres
                        }
                        LabeledField(strings.farmSetupCrop, crop, hint = if (crop.isNotBlank() && Crop.from(crop) == null) strings.cropNotKnown else null) { crop = it }
                        LabeledField(strings.farmSetupCropVariety, cropVariety) { cropVariety = it }
                        ChoiceChips(strings.cropStageQuestion, CropStage.entries, CropStage.from(cropStage), strings::nameFor, { cropStage = it.key })
                        SowingDayField(sowingDate, strings) { sowingDate = it }
                        ChoiceChips(strings.soilTypeQuestion, SoilType.entries, SoilType.from(soilType), strings::nameFor, { soilType = it.key })
                        Text(strings.soilFeelHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Text(strings.farmSetupIrrigationMethod, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                KnCard {
                    IrrigationMethodToggle(
                        selected = irrigationMethod,
                        strings = strings,
                        onSelect = { irrigationMethod = it },
                    )
                }
            }
            item {
                Text(strings.pumpSection, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                KnCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(strings.pumpSectionHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LabeledField(strings.pumpHpLabel, hp, KeyboardType.Decimal) { hp = it }
                        LabeledField(strings.pumpFlowLabel, flow, KeyboardType.Decimal) { flow = it }
                        LabeledField(strings.waterEveryLabel, everyDays, KeyboardType.Number) { everyDays = it }
                        LabeledField(strings.waterHoursLabel, hoursEach, KeyboardType.Decimal) { hoursEach = it }
                        LabeledField(strings.tariffLabel, tariff, KeyboardType.Decimal, hint = strings.tariffHint) { tariff = it }
                    }
                }
            }
            item {
                KnButton(
                    text = if (uiState.justSaved) strings.farmSetupSaved else strings.farmSetupSave,
                    icon = Icons.Rounded.CheckCircle,
                    onClick = {
                        viewModel.save(
                            state = state,
                            district = district,
                            taluka = taluka,
                            village = village,
                            farmSizeAcres = acres,
                            soilType = soilType,
                            crop = crop,
                            cropVariety = cropVariety,
                            irrigationMethod = irrigationMethod,
                            latitude = latitudeText.toDoubleOrNull(),
                            longitude = longitudeText.toDoubleOrNull(),
                            cropStage = cropStage,
                            sowingDate = sowingDate,
                            pumpHp = hp.positive(),
                            flowLitresPerHour = flow.positive(),
                            irrigationEveryDays = everyDays.positive()?.toInt()?.takeIf { it > 0 },
                            hoursPerIrrigation = hoursEach.positive(),
                            tariffRsPerKwh = tariff.positive(),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun LabeledField(
    label: String,
    value: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    hint: String? = null,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = hint?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboardType),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun IrrigationMethodToggle(
    selected: IrrigationMethod,
    strings: AppStrings,
    onSelect: (IrrigationMethod) -> Unit,
) {
    val options = listOf(
        IrrigationMethod.RAIN_FED to strings.farmSetupIrrigationRainFed,
        IrrigationMethod.IRRIGATED to strings.farmSetupIrrigationIrrigated,
        IrrigationMethod.DRIP to strings.farmSetupIrrigationDrip,
        IrrigationMethod.SPRINKLER to strings.farmSetupIrrigationSprinkler,
        IrrigationMethod.OTHER to strings.farmSetupIrrigationOther,
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (method, label) ->
            val isSelected = method == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .clickable { onSelect(method) }
                    .padding(vertical = 12.dp, horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = 10.dp),
                ) {
                    Text(
                        text = if (isSelected) "●" else "○",
                        color = if (isSelected) MaterialTheme.colorScheme.primary else KrishiTheme.colors.surfaceAlt,
                    )
                }
                Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SowingDayField(date: Instant?, strings: AppStrings, onPick: (Instant?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(strings.sowingDateLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        KnButton(
            text = date?.atZone(ZoneId.systemDefault())?.format(DateTimeFormatter.ofPattern("d MMM yyyy")) ?: strings.pickDate,
            onClick = { open = true },
            style = KnButtonStyle.Secondary,
            icon = Icons.Rounded.CalendarMonth,
        )
    }
    if (open) {
        // The picker works in UTC midnights; the farmer means the calendar day, so it is moved to noon local time.
        val state = rememberDatePickerState(initialSelectedDateMillis = date?.toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    onPick(state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant() })
                    open = false
                }) { Text(strings.pickDate) }
            },
            dismissButton = { TextButton(onClick = { onPick(null); open = false }) { Text(strings.clearDate) } },
        ) { DatePicker(state) }
    }
}

private fun String.positive(): Float? = replace(',', '.').toFloatOrNull()?.takeIf { it > 0f && it.isFinite() }

private fun Float?.typed(): String = this?.let { if (it == it.toInt().toFloat()) it.toInt().toString() else it.toString() }.orEmpty()

private fun formatAcres(acres: Float): String =
    if (acres == acres.toInt().toFloat()) acres.toInt().toString() else acres.toString()
