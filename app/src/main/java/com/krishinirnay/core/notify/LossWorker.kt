package com.krishinirnay.core.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.krishinirnay.core.loss.CropLossRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Duration

/** Every hour while a crop damage is not reported: Android 14 lets people swipe any notification away. */
class LossWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Parts {
        fun loss(): CropLossRepository
    }

    override suspend fun doWork(): Result {
        if (!EntryPointAccessors.fromApplication(applicationContext, Parts::class.java).loss().remindAgain()) {
            WorkManager.getInstance(applicationContext).cancelUniqueWork(NAME)
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "crop-loss"

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<LossWorker>(Duration.ofHours(1)).build())
        }
    }
}
