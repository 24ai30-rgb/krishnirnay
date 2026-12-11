package com.krishinirnay.core.data.repository

import com.krishinirnay.core.mock.SensorScenario
import com.krishinirnay.core.sensor.SensorFault

/**
 * Presenter/developer-triggerable overrides, implemented by whichever
 * [FieldStateRepository] is backed by the Narrative Engine. Callers
 * reach for this via `fieldStateRepository as? MockControls` and no-op
 * if absent — correctly disabled when Live Mode is active, since you
 * can't "simulate irrigation" (or any other scenario) on real sensor data.
 */
interface MockControls {
    fun triggerIrrigation()
    fun triggerDeviceDisconnect()
    fun triggerDeviceReconnect()

    /** While true, the demo pump is watering: the simulated soil gets wetter with every reading. */
    fun pumpWaters(on: Boolean)

    /** Jumps Mock Mode's simulated sensor readings to a specific scenario — see [SensorScenario]. */
    fun applySensorScenario(scenario: SensorScenario)

    /** Breaks the simulated sensor in one of the ways [com.krishinirnay.core.sensor.SensorHealth] can notice. */
    fun simulateSensorFault(fault: SensorFault)
}
