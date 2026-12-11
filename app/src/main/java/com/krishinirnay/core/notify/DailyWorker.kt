package com.krishinirnay.core.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.krishinirnay.core.followup.FollowUpRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Duration
import java.time.LocalDateTime

/** Runs once a day, also when the app is closed. At most one question a day. */
class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Parts {
        fun followUps(): FollowUpRepository
        fun notifier(): Notifier
    }

    override suspend fun doWork(): Result {
        val parts = EntryPointAccessors.fromApplication(applicationContext, Parts::class.java)
        if (!parts.notifier().allowed) return Result.success()
        parts.followUps().nextReminder()?.let {
            parts.notifier().askFollowUp(it)
            parts.followUps().markReminded(it.decisionId)
        }
        return Result.success()
    }

    companion object {
        private const val EVENING_HOUR = 18

        /** Around 6 pm, when the day's field work is done. */
        fun schedule(context: Context, now: LocalDateTime = LocalDateTime.now()) {
            val evening = now.withHour(EVENING_HOUR).withMinute(0)
            val first = if (now < evening) evening else evening.plusDays(1)
            val work = PeriodicWorkRequestBuilder<DailyWorker>(Duration.ofDays(1)).setInitialDelay(Duration.between(now, first)).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("daily", ExistingPeriodicWorkPolicy.KEEP, work)
        }
    }
}
