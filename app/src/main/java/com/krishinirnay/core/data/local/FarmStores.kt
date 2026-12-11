package com.krishinirnay.core.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.diary.Diary
import com.krishinirnay.core.diary.DiaryEntry
import com.krishinirnay.core.fertilizer.SoilHealthCard
import com.krishinirnay.core.followup.FollowUp
import com.krishinirnay.core.loss.LossState
import com.krishinirnay.core.privacy.PrivacyChoices
import com.krishinirnay.core.pump.PumpRun
import com.krishinirnay.core.pump.PumpSettings
import com.krishinirnay.core.savings.DayAdvice
import com.krishinirnay.core.sensor.SensorHealthState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * Everything the app saves on the phone beyond the profile, feedback and audit stores — one line each, so what is
 * kept is easy to see (and to list on the privacy screen). "Delete my data" clears the whole DataStore file.
 */
@Singleton
class FarmStores @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private fun <T> store(name: String, serializer: KSerializer<T>, default: T) =
        JsonStore(dataStore, scope, name, serializer, default)

    val sensorHealth = store("sensor_health_v1", SensorHealthState.serializer(), SensorHealthState())
    val settings = store("farm_settings_v1", FarmSettings.serializer(), FarmSettings())
    val soilCard = store("soil_card_v1", SoilHealthCard.serializer(), SoilHealthCard())

    /** Newest last. Real and demo waterings are kept apart by [WateringRecord.demo]. */
    val waterings = store("waterings_v1", ListSerializer(WateringRecord.serializer()), emptyList())

    /** Decisions the app will ask "Did it work?" about. */
    val followUps = store("follow_ups_v1", ListSerializer(FollowUp.serializer()), emptyList())

    val pumpSettings = store("pump_settings_v1", PumpSettings.serializer(), PumpSettings())

    /** Newest last, at most [com.krishinirnay.core.pump.PumpLog.MAX_RUNS]. */
    val pumpRuns = store("pump_runs_v1", ListSerializer(PumpRun.serializer()), emptyList())

    /** One line per day: what the engine said about water. The savings tracker reads it. */
    val dailyAdvice = store("daily_advice_v1", ListSerializer(DayAdvice.serializer()), emptyList())

    /** At most [Diary.MAX_ENTRIES]; the photos are files in the app's `diary` folder. */
    val diary = store("diary_v1", ListSerializer(DiaryEntry.serializer()), emptyList())

    /** The crop-damage case the farmer is reporting. Mock Mode has its own, so a demo can't overwrite a real one. */
    val loss = store("crop_loss_v1", LossState.serializer(), LossState())
    val lossDemo = store("crop_loss_demo_v1", LossState.serializer(), LossState())

    /** People the farmer sends today's decision to. */
    val family = store("family_v1", ListSerializer(FamilyContact.serializer()), emptyList())

    val privacy = store("privacy_choices_v1", PrivacyChoices.serializer(), PrivacyChoices())

    companion object {
        const val MAX_WATERINGS = 200
    }
}

/** What the farmer tells the app about their pump and watering habit. Everything can stay empty. */
@Serializable
data class FarmSettings(
    val pumpHp: Float? = null,
    val flowLitresPerHour: Float? = null,
    val irrigationEveryDays: Int? = null,
    val hoursPerIrrigation: Float? = null,
    /** The farmer's own electricity price. Never filled in by the app: it differs by state and connection. */
    val tariffRsPerKwh: Float? = null,
    /** Savings are counted from the day these values were saved, never backwards. */
    val savedAtMillis: Long? = null,
    /** Optional AgriStack Farmer ID. */
    val farmerId: String = "",
)

/** One watering of the field: by the pump, or because the farmer tapped "I watered today" ([hours] is not known then). */
@Serializable
data class WateringRecord(val atMillis: Long, val litres: Float? = null, val demo: Boolean = false, val hours: Float? = null)

@Serializable
data class FamilyContact(val name: String, val phone: String)
