package com.krishinirnay.core.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.krishinirnay.core.common.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.FloatBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Runs the bundled `assets/models/risk_model.onnx` on the phone. Loaded once, on first use, off the main thread. */
@Singleton
class OnnxModelRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatcherProvider: DispatcherProvider,
) {
    private val loadMutex = Mutex()
    private var session: OrtSession? = null
    private var loadAttempted = false

    private suspend fun getSession(): OrtSession? = loadMutex.withLock {
        if (!loadAttempted) {
            loadAttempted = true
            session = runCatching {
                val modelBytes = context.assets.open(MODEL_ASSET_PATH).use { it.readBytes() }
                OrtEnvironment.getEnvironment().createSession(modelBytes)
            }.getOrNull()
        }
        session
    }

    /** One row in, the class probabilities out. Null if the model can't be loaded or run: the app works without it. */
    suspend fun run(input: FloatArray): FloatArray? = withContext(dispatcherProvider.default) {
        val activeSession = getSession() ?: return@withContext null
        runCatching {
            OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), FloatBuffer.wrap(input), longArrayOf(1, input.size.toLong())).use { tensor ->
                activeSession.run(mapOf(activeSession.inputNames.first() to tensor), setOf(OUTPUT)).use { result ->
                    @Suppress("UNCHECKED_CAST")
                    (result[0].value as Array<FloatArray>).first()
                }
            }
        }.getOrNull()
    }

    companion object {
        const val MODEL_ASSET_PATH = "models/risk_model.onnx"
        private const val OUTPUT = "probabilities"
    }
}
