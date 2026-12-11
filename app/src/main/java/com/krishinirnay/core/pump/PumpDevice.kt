package com.krishinirnay.core.pump

import kotlinx.coroutines.flow.StateFlow

enum class PumpLinkState {
    /** No Realtime Database address in this build, or nobody is logged in. */
    NOT_SET_UP,
    CONNECTING,
    NO_INTERNET,
    READY,
}

/** All times in [status] are in this phone's clock. */
data class PumpLink(val state: PumpLinkState, val status: PumpStatus = PumpStatus())

/** What the app changes. Null = leave as it is. */
data class PumpCommand(
    val on: Boolean? = null,
    val mode: PumpMode? = null,
    val maxRunMinutes: Int? = null,
    val waitForPower: Boolean? = null,
)

/** The way to the pump: the demo pump in Mock Mode, the Realtime Database in Live Mode. */
interface PumpDevice {
    val link: StateFlow<PumpLink>

    /** False when the command did not arrive. It is never kept and sent later: a late "ON" would be dangerous. */
    suspend fun send(command: PumpCommand): Boolean
}
