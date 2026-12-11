package com.krishinirnay.network

import com.krishinirnay.core.network.DeviceLocator
import com.krishinirnay.core.network.ServerLocator
import com.krishinirnay.core.network.ServerRedirectInterceptor
import com.krishinirnay.core.network.boardOnItsOwnWifi
import com.krishinirnay.core.network.parseDeviceReply
import com.krishinirnay.core.network.parseDiscoveryReply
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** Sensors and pump go straight to the ESP32 when it is there; everything else, and everything without it, to the server. */
class DeviceFirstTest {
    private val board = "http://10.0.0.7:80/".toHttpUrl()
    private val laptop = "http://10.0.0.5:8000/".toHttpUrl()
    private val asked = mutableListOf<String>()
    private var boardError: IOException? = null
    private var searches = 0

    private fun client(found: HttpUrl?) = OkHttpClient.Builder()
        .addInterceptor(ServerRedirectInterceptor(ServerLocator(laptop) { null }, DeviceLocator { searches++; found }))
        .addInterceptor { chain ->
            val url = chain.request().url
            asked += "${chain.request().method} ${url.host}${url.encodedPath}"
            if (url.host == board.host) boardError?.let { throw it }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body("{}".toResponseBody()).build()
        }.build()

    private fun OkHttpClient.get(path: String) = newCall(Request.Builder().url("http://127.0.0.1:8000/$path").build()).execute().close()
    private fun OkHttpClient.command() =
        newCall(Request.Builder().url("http://127.0.0.1:8000/v1/irrigation/commands").post("{}".toRequestBody()).build()).execute().close()

    @Test
    fun `sensors and pump go to the board, photos and weather to the server`() {
        val client = client(board)
        client.get("api/latest-sensor")
        client.get("v1/irrigation")
        client.command()
        client.get("v1/weather")
        assertEquals(
            listOf("GET 10.0.0.7/api/latest-sensor", "GET 10.0.0.7/v1/irrigation", "POST 10.0.0.7/v1/irrigation/commands", "GET 10.0.0.5/v1/weather"),
            asked,
        )
        assertEquals("the board is looked for only once", 1, searches)
    }

    @Test
    fun `without a board the server answers, and the board is not looked for at every poll`() {
        val client = client(null)
        repeat(3) { client.get("v1/irrigation") }
        assertEquals(List(3) { "GET 10.0.0.5/v1/irrigation" }, asked)
        assertEquals(1, searches)
    }

    @Test
    fun `a board that is gone is replaced by the server`() {
        boardError = ConnectException("Failed to connect to /10.0.0.7:80")
        client(board).command()
        assertEquals(listOf("POST 10.0.0.7/v1/irrigation/commands", "POST 10.0.0.5/v1/irrigation/commands"), asked)
    }

    @Test
    fun `a pump command that may have arrived is never sent twice`() {
        boardError = SocketTimeoutException("timeout")
        assertThrows(IOException::class.java) { client(board).command() }
        assertEquals(listOf("POST 10.0.0.7/v1/irrigation/commands"), asked)
    }

    @Test
    fun `the board's answers are told apart from the laptop's`() {
        assertEquals(board, parseDeviceReply("KRISHINIRNAY_DEVICE:10.0.0.7:80\n"))
        assertNull(parseDeviceReply("KRISHINIRNAY_DEVICE?")) // our own broadcast
        // The board also answers older apps as "server" on port 80. It is not the server for photos and weather.
        assertNull(parseDiscoveryReply("KRISHINIRNAY_SERVER:10.0.0.7:80"))
    }

    @Test
    fun `on the board's own Wi-Fi the board is its fixed address, on any other network it must answer first`() {
        assertEquals("http://192.168.4.1/".toHttpUrl(), boardOnItsOwnWifi(listOf("10.84.2.7", "192.168.4.2")))
        assertNull(boardOnItsOwnWifi(listOf("10.84.2.7", "192.168.43.1")))
        assertNull(boardOnItsOwnWifi(emptyList()))
    }

    @Test
    fun `a board that announced itself is used without asking, and asked for again once it is lost`() {
        val board = "http://10.142.17.174/".toHttpUrl()
        var announced: HttpUrl? = board
        var asked = 0
        val locator = DeviceLocator(ask = { asked++; null }, heard = { announced })
        assertEquals(board, locator.find())
        assertEquals(0, asked)
        locator.lost(board)
        announced = null
        assertNull(locator.find())
        assertEquals(1, asked)
    }
}
