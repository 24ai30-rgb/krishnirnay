package com.krishinirnay.network

import com.krishinirnay.core.network.HealthApiService
import com.krishinirnay.core.network.ServerState
import com.krishinirnay.core.network.ServerStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class ServerStatusTest {
    private class FakeApi(val answer: suspend (call: Int) -> Response<ResponseBody>) : HealthApiService {
        var calls = 0
        override suspend fun health() = answer(++calls)
    }

    private val ok: Response<ResponseBody> = Response.success("{}".toResponseBody())
    private val waking: Response<ResponseBody> = Response.error(503, "".toResponseBody())

    @Test
    fun `a server that answers at once is never called starting`() = runTest {
        val status = ServerStatus(backgroundScope, FakeApi { delay(500); ok }) { true }
        status.wake()
        runCurrent()
        assertEquals(ServerState.CHECKING, status.state.value)
        advanceTimeBy(501)
        assertEquals(ServerState.READY, status.state.value)
    }

    @Test
    fun `a sleeping server is said to be starting until it answers`() = runTest {
        val status = ServerStatus(backgroundScope, FakeApi { call -> if (call < 5) waking else ok }) { true }
        status.wake()
        advanceTimeBy(2_500)
        assertEquals(ServerState.STARTING, status.state.value)
        advanceTimeBy(10_000)
        assertEquals(ServerState.READY, status.state.value)
    }

    @Test
    fun `it gives up after 90 seconds, and without a network at once`() = runTest {
        val api = FakeApi { throw java.io.IOException("refused") }
        val status = ServerStatus(backgroundScope, api) { true }
        status.wake()
        advanceTimeBy(89_000)
        assertEquals(ServerState.STARTING, status.state.value)
        advanceTimeBy(2_000)
        assertEquals(ServerState.UNREACHABLE, status.state.value)

        val offline = ServerStatus(backgroundScope, FakeApi { error("must not be called") }) { false }
        offline.wake()
        runCurrent()
        assertEquals(ServerState.UNREACHABLE, offline.state.value)
    }
}
