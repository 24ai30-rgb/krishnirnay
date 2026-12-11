package com.krishinirnay

import android.app.Application
import com.krishinirnay.core.audit.DecisionAuditRecorder
import com.krishinirnay.core.followup.FarmRecorder
import com.krishinirnay.core.notify.DailyWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class KrishiNirnayApp : Application() {

    @Inject
    lateinit var decisionAuditRecorder: DecisionAuditRecorder

    @Inject
    lateinit var farmRecorder: FarmRecorder

    override fun onCreate() {
        super.onCreate()
        decisionAuditRecorder.start()
        farmRecorder.start()
        DailyWorker.schedule(this)
    }
}
