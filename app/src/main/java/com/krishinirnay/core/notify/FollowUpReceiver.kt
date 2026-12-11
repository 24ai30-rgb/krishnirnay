package com.krishinirnay.core.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.followup.FollowUpAnswer
import com.krishinirnay.core.followup.FollowUpRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** One tap on "Yes, it worked" in the notification. Not exported: only this app's own notification can reach it. */
@AndroidEntryPoint
class FollowUpReceiver : BroadcastReceiver() {
    @Inject lateinit var followUps: FollowUpRepository
    @Inject lateinit var notifier: Notifier
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val answer = FollowUpAnswer.entries.firstOrNull { it.name == intent.action } ?: return
        val decisionId = intent.getStringExtra(DECISION_ID) ?: return
        val pending = goAsync()
        scope.launch {
            try {
                followUps.answer(decisionId, answer)
                notifier.closeFollowUp()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val DECISION_ID = "decisionId"
    }
}
