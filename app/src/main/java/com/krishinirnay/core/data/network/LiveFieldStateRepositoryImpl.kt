package com.krishinirnay.core.data.network

import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.data.composite.FieldDecisionResolver
import com.krishinirnay.core.data.local.FieldStateCache
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.data.model.DeviceStatus
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.PestResult
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.data.composite.plusMeasured
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.SyncStatus
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.decision.RecommendationOutcome
import com.krishinirnay.core.network.SensorApiService
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Singleton
class LiveFieldStateRepositoryImpl @Inject constructor(
    @ApplicationScope private val scope: CoroutineScope,
    private val sensorApiService: SensorApiService,
    private val fieldStateCache: FieldStateCache,
    private val settingsRepository: SettingsRepository,
    private val fieldDecisionResolver: FieldDecisionResolver,
) : FieldStateRepository {

    private val _fieldState = MutableStateFlow(initialFieldState())

    override val fieldState: StateFlow<FieldState> =
        _fieldState.asStateFlow()

    /** The last reading exactly as the device sent it, so that it can be judged again when its age changes. */
    private var lastRaw: SensorReading? = null

    private val _syncStatus = MutableStateFlow(
        SyncStatus(
            isOnline = false,
            lastSyncedAt = null,
            source = AppMode.LIVE,
        ),
    )

    override val syncStatus: StateFlow<SyncStatus> =
        _syncStatus.asStateFlow()

    init {
        scope.launch {

            // Restore cached state first.
            fieldStateCache.load(AppMode.LIVE)?.let { cached ->
                _fieldState.value = cached.copy(
                    dataSource = AppMode.LIVE,
                )

                _syncStatus.value = SyncStatus(
                    isOnline = cached.deviceStatus.isOnline,
                    lastSyncedAt = cached.deviceStatus.lastSeenAt,
                    source = AppMode.LIVE,
                )
            }

            // Continuously check ESP32 sensor data.
            while (isActive) {
                fetchLatestSensor()
                delay(5000)
            }
        }
    }

    override suspend fun refresh() {
        fetchLatestSensor()
    }

    override suspend fun recordDiseaseResult(
        result: DiseaseResult,
    ) {
        val current = _fieldState.value

        val decision = fieldDecisionResolver.evaluate(
            sensors = current.sensors,
            modelOutput = null,
            diseaseResult = result,
            pestResult = current.pestResult,
            deviceOnline = current.deviceStatus.isOnline,
            sensorProblems = current.sensorProblems,
        )

        val next = current.copy(
            diseaseResult = result,
            decision = decision,
        )

        _fieldState.value = next
        fieldStateCache.save(next)
    }

    override suspend fun recordPestResult(
        result: PestResult,
    ) {
        val current = _fieldState.value

        val decision = fieldDecisionResolver.evaluate(
            sensors = current.sensors,
            modelOutput = null,
            diseaseResult = current.diseaseResult,
            pestResult = result,
            deviceOnline = current.deviceStatus.isOnline,
            sensorProblems = current.sensorProblems,
        )

        val next = current.copy(
            pestResult = result,
            decision = decision,
        )

        _fieldState.value = next
        fieldStateCache.save(next)
    }

    private suspend fun fetchLatestSensor() {
        try {
            val response = sensorApiService.getLatestSensor()

            if (!response.isSuccessful) {
                throw RuntimeException(
                    "Sensor API HTTP ${response.code()}",
                )
            }

            val body = response.body()
                ?: throw RuntimeException(
                    "Empty sensor response",
                )

            val data = body.data
                ?: throw RuntimeException(
                    "Sensor data not available yet",
                )

            val timestamp = parseTimestamp(data.timestamp)

            val raw = SensorReading(
                // Outside the possible range on purpose: the sensor check below then reports the soil sensor as faulty.
                soilMoisturePct = data.soil_moisture ?: -1f,
                temperatureC = data.temperature,
                humidityPct = data.humidity,
                timestamp = timestamp,
            )

            val previous = _fieldState.value
            val (sensors, problems) = fieldDecisionResolver.check(AppMode.LIVE, raw, lastSeenAt = timestamp)

            val decision = fieldDecisionResolver.evaluate(
                sensors = sensors,
                modelOutput = null,
                diseaseResult = previous.diseaseResult,
                pestResult = previous.pestResult,
                deviceOnline = true,
                sensorProblems = problems,
            )

            val next = FieldState(
                fieldId = LIVE_FIELD_ID,
                sensors = sensors,
                deviceStatus = DeviceStatus(
                    isOnline = true,
                    lastSeenAt = timestamp,
                ),
                decision = decision,
                diseaseResult = previous.diseaseResult,
                pestResult = previous.pestResult,
                history = previous.history.plusMeasured(sensors, HISTORY_LIMIT),
                dataSource = AppMode.LIVE,
                sensorProblems = problems,
            )

            lastRaw = raw
            _fieldState.value = next

            _syncStatus.value = SyncStatus(
                isOnline = true,
                lastSyncedAt = timestamp,
                source = AppMode.LIVE,
            )

            settingsRepository.setLastSyncedAt(timestamp)

            fieldStateCache.save(next)

            android.util.Log.d(
                "ESP32_SENSOR",
                "Sensor data received successfully. " +
                    "Moisture=${data.soil_moisture}, " +
                    "Temperature=${data.temperature}, " +
                    "Humidity=${data.humidity}",
            )

        } catch (error: Exception) {

            android.util.Log.e(
                "ESP32_SENSOR",
                "Sensor fetch failed: ${error.message}",
                error,
            )

            /*
             * IMPORTANT:
             * Keep the last known sensor VALUES on screen — never blank
             * them just because one poll failed. But do mark the
             * connection itself offline/stale so the UI can honestly
             * show CACHED instead of silently continuing to claim LIVE
             * (see DataSourceStatus). Previously this branch echoed
             * back `current.deviceStatus.isOnline` unchanged, so once a
             * single poll had ever succeeded, `isOnline` stayed true
             * forever even if the server/ESP32 went unreachable for the
             * rest of the session — that was the "stale cache mistaken
             * for live" bug.
             */
            val current = _fieldState.value

            _syncStatus.value = SyncStatus(
                isOnline = false,
                // The last REAL sync — never the startup placeholder's
                // timestamp, which made "no data yet" look like a fresh cache.
                lastSyncedAt = _syncStatus.value.lastSyncedAt,
                source = AppMode.LIVE,
            )

            // No device, or not for a long time: decide again without it, from the estimate when there is one.
            val (sensors, problems) = fieldDecisionResolver.check(
                AppMode.LIVE,
                lastRaw ?: current.sensors,
                lastSeenAt = current.deviceStatus.lastSeenAt,
            )
            val next = current.copy(
                sensors = sensors,
                sensorProblems = problems,
                deviceStatus = current.deviceStatus.copy(isOnline = false),
                decision = fieldDecisionResolver.evaluate(
                    sensors = sensors,
                    modelOutput = null,
                    diseaseResult = current.diseaseResult,
                    pestResult = current.pestResult,
                    deviceOnline = false,
                    sensorProblems = problems,
                ),
                dataSource = AppMode.LIVE,
            )
            if (next != current) {
                _fieldState.value = next
                fieldStateCache.save(next)
            }
        }
    }

    private fun parseTimestamp(
        value: String?,
    ): Instant {

        if (value.isNullOrBlank()) {
            return Instant.now()
        }

        return runCatching {
            Instant.parse(value)
        }.getOrElse {
            Instant.now()
        }
    }

    private fun initialFieldState(): FieldState {

        val now = Instant.now()

        // Placeholder until the first reading: unknown air values stay null
        // so nothing (e.g. the ML risk call) mistakes 0 °C / 0 % for real data.
        val sensors = SensorReading(
            soilMoisturePct = 0f,
            temperatureC = null,
            humidityPct = null,
            timestamp = now,
            moistureSource = MoistureSource.NONE,
        )

        val decision = DecisionOutput(
            overallRisk = RiskLevel.UNKNOWN,
            waterStressRisk = RiskLevel.UNKNOWN,
            heatRisk = RiskLevel.UNKNOWN,
            cropHealthRisk = RiskLevel.UNKNOWN,
            recommendation = RecommendationOutcome.NotEnoughData,
            confidence = 0f,
            reasons = emptyList(),
        )

        return FieldState(
            fieldId = LIVE_FIELD_ID,
            sensors = sensors,
            deviceStatus = DeviceStatus(
                isOnline = false,
                lastSeenAt = now,
            ),
            decision = decision,
            diseaseResult = null,
            history = emptyList(),
            dataSource = AppMode.LIVE,
        )
    }

    private companion object {

        const val LIVE_FIELD_ID = "esp32-field-1"

        const val HISTORY_LIMIT = 100
    }
}