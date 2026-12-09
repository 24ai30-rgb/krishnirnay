package com.krishinirnay

import android.app.Application
import com.krishinirnay.core.audit.DecisionAuditRecorder
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class KrishiNirnayApp : Application() {

    @Inject
    lateinit var decisionAuditRecorder: DecisionAuditRecorder

    override fun onCreate() {
        super.onCreate()
        decisionAuditRecorder.start()
    }
}
