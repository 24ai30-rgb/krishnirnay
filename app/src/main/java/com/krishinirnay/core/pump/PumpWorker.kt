package com.krishinirnay.core.pump

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Looks after the pump while the app is closed. Android allows this every 15 minutes at best, so the short safety
 * times (longest run, lost Wi-Fi) are also kept by the device itself.
 */
class PumpWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Parts {
        fun pump(): PumpController
        fun field(): FieldStateRepository
        fun weather(): WeatherRepository
    }

    override suspend fun doWork(): Result {
        val parts = EntryPointAccessors.fromApplication(applicationContext, Parts::class.java)
        val view = withTimeoutOrNull(CONNECT_WAIT_MS) { parts.pump().view.first { it.link.state == PumpLinkState.READY } } ?: return Result.success()
        if (view.status.mode == PumpMode.MANUAL && !view.status.commandOn) {
            cancel(applicationContext)
            return Result.success()
        }
        parts.weather().refresh()
        parts.field().refresh()
        delay(SENSOR_WAIT_MS)
        parts.pump().check()
        return Result.success()
    }

    companion object {
        private const val NAME = "pump"
        private const val CONNECT_WAIT_MS = 30_000L
        private const val SENSOR_WAIT_MS = 10_000L

        /** Called when AUTO or a run starts; the worker ends itself when there is nothing left to watch. */
        fun schedule(context: Context) {
            val work = PeriodicWorkRequestBuilder<PumpWorker>(Duration.ofMinutes(15))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, work)
        }

        fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(NAME)
    }
}
