package com.krishinirnay.core.loss

import android.content.Context
import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import com.krishinirnay.core.notify.LossWorker
import com.krishinirnay.core.notify.Notifier
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

/** The one open damage case, its reminder, and whether to ask "Was your crop damaged?". Demo and real cases never mix. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class CropLossRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val farm: FarmStores,
    private val settings: SettingsRepository,
    private val notifier: Notifier,
    weather: WeatherRepository,
    fieldState: FieldStateRepository,
) {
    private fun store(mode: AppMode) = if (mode == AppMode.MOCK) farm.lossDemo else farm.loss
    private val store get() = store(settings.appMode.value)

    val state: Flow<LossState> = settings.appMode.flatMapLatest { store(it).flow }

    /** Not null = something happened that may have damaged the crop, and the farmer has not answered yet. */
    val ask: Flow<LossTrigger?> = combine(weather.weather, fieldState.fieldState, state) { w, field, state ->
        CropLoss.trigger(w, field.diseaseResult, field.pestResult, Instant.now())?.takeIf { CropLoss.shouldAsk(it, state) }
    }.distinctUntilChanged()

    /** Keeps the reminder in step with the case, also after a switch between Live and Mock Mode. */
    fun start() {
        scope.launch { state.distinctUntilChanged().collect { remind(store.read().case) } }
    }

    suspend fun open(cause: LossCause?, atMillis: Long = System.currentTimeMillis()) = store.update { it.copy(case = LossCase(atMillis, cause)) }

    suspend fun fine(trigger: LossTrigger) = store.update { it.copy(fine = (it.fine + trigger.key).takeLast(REMEMBERED)) }

    suspend fun change(transform: (LossCase) -> LossCase) = store.update { it.copy(case = it.case?.let(transform)) }

    suspend fun close() = store.update { it.copy(case = null) }

    /** For the hourly worker: puts the reminder back if it was swiped away. False = nothing left to remind about. */
    suspend fun remindAgain(): Boolean = store.read().case.let { remind(it); it != null && it.reportedAtMillis == null }

    private fun remind(case: LossCase?) {
        if (case != null && case.reportedAtMillis == null) {
            notifier.lossDeadline(CropLoss.deadlineMillis(case))
            LossWorker.schedule(context)
        } else {
            notifier.closeLossDeadline()
        }
    }

    private companion object {
        const val REMEMBERED = 30
    }
}
