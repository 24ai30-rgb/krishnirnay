package com.krishinirnay

import android.app.Application
import com.krishinirnay.core.audit.DecisionAuditRecorder
import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.followup.FarmRecorder
import com.krishinirnay.core.notify.DailyWorker
import com.krishinirnay.core.pump.PumpController
import com.krishinirnay.core.pump.PumpLinkState
import com.krishinirnay.core.pump.PumpMode
import com.krishinirnay.core.pump.PumpWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltAndroidApp
class KrishiNirnayApp : Application() {

    @Inject
    lateinit var decisionAuditRecorder: DecisionAuditRecorder

    @Inject
    lateinit var farmRecorder: FarmRecorder

    @Inject
    lateinit var pumpController: PumpController

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        decisionAuditRecorder.start()
        farmRecorder.start()
        pumpController.start()
        // The worker looks after the real pump while the app is closed, and ends itself when nothing is left to watch.
        scope.launch {
            pumpController.view.map { !it.demo && it.link.state == PumpLinkState.READY && (it.status.commandOn || it.status.mode == PumpMode.AUTO) }
                .distinctUntilChanged().collect { if (it) PumpWorker.schedule(this@KrishiNirnayApp) }
        }
        DailyWorker.schedule(this)
    }
}
