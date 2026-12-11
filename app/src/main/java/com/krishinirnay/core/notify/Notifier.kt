package com.krishinirnay.core.notify

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.krishinirnay.MainActivity
import com.krishinirnay.R
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.designsystem.strings.AppStrings
import com.krishinirnay.core.designsystem.strings.answerText
import com.krishinirnay.core.designsystem.strings.appStringsFor
import com.krishinirnay.core.designsystem.strings.didItWork
import com.krishinirnay.core.designsystem.strings.followUpText
import com.krishinirnay.core.designsystem.strings.lossRule
import com.krishinirnay.core.designsystem.strings.lossTimeOver
import com.krishinirnay.core.designsystem.strings.lossTitle
import com.krishinirnay.core.designsystem.strings.stormText
import com.krishinirnay.core.designsystem.strings.stormTitle
import com.krishinirnay.core.designsystem.strings.tr
import com.krishinirnay.core.followup.FollowUp
import com.krishinirnay.core.followup.FollowUpAnswer
import com.krishinirnay.core.gov.CROP_INSURANCE_HELPLINE
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Everything the app shows outside its own window. All of it is made on the phone: no push service. */
@Singleton
class Notifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) {
    private val manager = NotificationManagerCompat.from(context)
    private val strings: AppStrings get() = appStringsFor(settings.language.value)

    val allowed: Boolean get() = manager.areNotificationsEnabled()

    /** "Did it work?" with the three answers as buttons: no need to open the app. */
    fun askFollowUp(item: FollowUp) {
        val s = strings
        val text = s.followUpText(item)
        show(FOLLOW_UP_ID, REMINDERS, s.didItWork, text) {
            FollowUpAnswer.entries.forEach { answer ->
                val intent = Intent(context, FollowUpReceiver::class.java).setAction(answer.name).putExtra(FollowUpReceiver.DECISION_ID, item.decisionId)
                addAction(0, s.answerText(answer), PendingIntent.getBroadcast(context, answer.ordinal, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
        }
    }

    /** Stays with a running countdown until the farmer says it is reported (see LossWorker). */
    fun lossDeadline(deadlineMillis: Long) {
        val s = strings
        show(LOSS_ID, WARNINGS, s.lossTitle, if (deadlineMillis > System.currentTimeMillis()) s.lossRule else s.lossTimeOver) {
            setOngoing(true).setAutoCancel(false).setOnlyAlertOnce(true)
            setWhen(deadlineMillis).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$CROP_INSURANCE_HELPLINE"))
            addAction(0, CROP_INSURANCE_HELPLINE, PendingIntent.getActivity(context, LOSS_ID, dial, PendingIntent.FLAG_IMMUTABLE))
        }
    }

    fun closeLossDeadline() = manager.cancel(LOSS_ID)

    fun storm() = strings.let { s -> show(STORM_ID, WARNINGS, s.stormTitle, s.stormText) }

    fun closeFollowUp() = manager.cancel(FOLLOW_UP_ID)

    @SuppressLint("MissingPermission") // [allowed] is the same check; without the permission nothing is posted
    private fun show(id: Int, channel: String, title: String, text: String, more: NotificationCompat.Builder.() -> Unit = {}) {
        if (!allowed) return
        makeChannels()
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_sprout)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (channel == WARNINGS) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .setAutoCancel(true)
            .apply(more)
            .build()
        manager.notify(id, notification)
    }

    /** Safe to repeat; also renames the channels after a language change. */
    private fun makeChannels() {
        val s = strings
        val system = context.getSystemService(NotificationManager::class.java)
        system.createNotificationChannel(NotificationChannel(REMINDERS, s.tr("Reminders", "याद दिलाना", "आठवण"), NotificationManager.IMPORTANCE_DEFAULT))
        system.createNotificationChannel(NotificationChannel(WARNINGS, s.tr("Warnings", "चेतावनी", "इशारे"), NotificationManager.IMPORTANCE_HIGH))
    }

    private companion object {
        const val REMINDERS = "reminders"
        const val WARNINGS = "warnings"
        const val FOLLOW_UP_ID = 1
        const val LOSS_ID = 2
        const val STORM_ID = 3
    }
}
