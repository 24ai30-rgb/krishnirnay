package com.krishinirnay.network

import com.krishinirnay.core.network.isConnectFailure
import com.krishinirnay.core.network.parseDiscoveryReply
import com.krishinirnay.core.network.withServer
import java.net.ConnectException
import java.net.SocketTimeoutException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerLocatorTest {

    @Test
    fun `the laptop's discovery reply becomes the server address`() {
        assertEquals("http://10.177.208.148:8000/".toHttpUrl(), parseDiscoveryReply("KRISHINIRNAY_SERVER:10.177.208.148:8000\n"))
        assertNull(parseDiscoveryReply("KRISHINIRNAY_DISCOVER")) // our own broadcast, or anything else
        assertNull(parseDiscoveryReply("KRISHINIRNAY_SERVER:not a host"))
    }

    @Test
    fun `a request keeps its path and query but moves to the found server`() {
        val request = Request.Builder().url("http://127.0.0.1:8000/v1/weather?state=Maharashtra").build()

        val moved = request.withServer("http://10.0.0.5:8000/".toHttpUrl())

        assertEquals("http://10.0.0.5:8000/v1/weather?state=Maharashtra", moved.url.toString())
    }

    @Test
    fun `only unreachable-server errors trigger a search, never a slow reply`() {
        assertTrue(ConnectException("Failed to connect to /127.0.0.1:8000").isConnectFailure())
        assertTrue(SocketTimeoutException("failed to connect to /10.0.0.5 (port 8000) after 5000ms").isConnectFailure())
        assertFalse(SocketTimeoutException("timeout").isConnectFailure()) // read timeout: resending would duplicate it
    }
}
