package com.krishinirnay.core.network

import com.krishinirnay.BuildConfig
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

private const val DISCOVERY_PORT = 4210
private const val DISCOVERY_MESSAGE = "KRISHINIRNAY_DISCOVER"
private const val REPLY_PREFIX = "KRISHINIRNAY_SERVER:"
private const val DISCOVERY_WAIT_MS = 1_500
private const val DEVICE_MESSAGE = "KRISHINIRNAY_DEVICE?"
private const val DEVICE_PREFIX = "KRISHINIRNAY_DEVICE:"
private const val DEVICE_WAIT_MS = 1_000
private const val DEVICE_ASK_EVERY_MS = 6_000L
private const val DEVICE_PORT = 80

// The board answers at once; only while it talks to a laptop that has just gone can it take a few seconds.
private const val DEVICE_CONNECT_MS = 3_000
private const val DEVICE_READ_MS = 5_000

/**
 * Where the KrishiNirnay server is. Requests start at the build's base URL
 * (127.0.0.1 through `adb reverse` over USB). When that can't be reached, the
 * phone asks the local network exactly like the ESP32 does — a UDP broadcast
 * on port 4210 that the laptop answers with its current IP — so the app keeps
 * working over Wi-Fi without the USB cable, even after the hotspot hands the
 * laptop a new address.
 */
@Singleton
class ServerLocator internal constructor(private val default: HttpUrl, private val discover: () -> HttpUrl?) {

    @Inject
    constructor() : this(BuildConfig.SERVER_BASE_URL.toHttpUrl(), { askNetwork(DISCOVERY_MESSAGE, DISCOVERY_WAIT_MS, ::parseDiscoveryReply) })

    @Volatile
    var current: HttpUrl = default
        private set

    /** A different server to try after [failed] couldn't be reached, or null if there is none. */
    @Synchronized
    fun alternativeTo(failed: HttpUrl): HttpUrl? {
        if (!current.sameServerAs(failed)) return current // another request already switched
        val next = discover()?.takeUnless { it.sameServerAs(failed) }
            ?: default.takeUnless { it.sameServerAs(failed) } // USB may be plugged back in
            ?: return null
        current = next
        return next
    }
}

/**
 * The ESP32 itself, on the same Wi-Fi or on this phone's hotspot. It answers the sensor and pump addresses of the
 * server on its own, so live monitoring and the pump need no laptop: power on the board is enough.
 */
@Singleton
class DeviceLocator internal constructor(private val ask: () -> HttpUrl?) {

    @Inject
    constructor() : this({ askNetwork(DEVICE_MESSAGE, DEVICE_WAIT_MS, ::parseDeviceReply) })

    @Volatile
    private var board: HttpUrl? = null
    private var askedAt: Long? = null

    /** The board, or null when there is none. Asks the network again after a short while only, so polling stays quick. */
    fun find(): HttpUrl? = board ?: synchronized(this) {
        val now = System.nanoTime() / 1_000_000
        if (board == null && askedAt.let { it == null || now - it >= DEVICE_ASK_EVERY_MS }) {
            board = ask()
            askedAt = System.nanoTime() / 1_000_000
        }
        board
    }

    @Synchronized
    fun lost(failed: HttpUrl) {
        if (board == failed) board = null
    }
}

/** One UDP question to everybody on the local network; the first reply that [parse] understands. */
private fun askNetwork(question: String, waitMs: Int, parse: (String) -> HttpUrl?): HttpUrl? = runCatching {
    DatagramSocket().use { socket ->
        socket.broadcast = true
        socket.soTimeout = waitMs
        val message = question.toByteArray()
        for (address in broadcastAddresses()) {
            runCatching { socket.send(DatagramPacket(message, message.size, address, DISCOVERY_PORT)) }
        }
        val buffer = ByteArray(128)
        val deadline = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < deadline) {
            val packet = DatagramPacket(buffer, buffer.size)
            socket.receive(packet) // throws SocketTimeoutException when nothing answers
            parse(String(packet.data, 0, packet.length))?.let { return it }
        }
        null
    }
}.getOrNull()

// Every interface's own broadcast address: works whether the phone is a
// Wi-Fi client or is itself the hotspot the others joined.
private fun broadcastAddresses(): List<InetAddress> =
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.interfaceAddresses }
        .mapNotNull { it.broadcast } + InetAddress.getByName("255.255.255.255")

/**
 * Sensor and pump requests go straight to the ESP32 when [device] finds it. Everything else, and those without a
 * board, goes to [ServerLocator.current]; on a connection failure, finds the server again and retries once.
 */
class ServerRedirectInterceptor(private val locator: ServerLocator, private val device: DeviceLocator) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (original.boardCanAnswer()) {
            device.find()?.let { board ->
                try {
                    return chain.withConnectTimeout(DEVICE_CONNECT_MS, TimeUnit.MILLISECONDS)
                        .withReadTimeout(DEVICE_READ_MS, TimeUnit.MILLISECONDS)
                        .proceed(original.withServer(board))
                } catch (error: IOException) {
                    device.lost(board)
                    // The board may have got this command already: never send it a second time.
                    if (original.method != "GET" && !error.isConnectFailure()) throw error
                }
            }
        }
        val server = locator.current
        return try {
            chain.proceed(original.withServer(server))
        } catch (error: IOException) {
            if (!error.isConnectFailure()) throw error
            val next = locator.alternativeTo(server) ?: throw error
            chain.proceed(original.withServer(next))
        }
    }
}

/**
 * "KRISHINIRNAY_SERVER:10.1.2.3:8000" -> http://10.1.2.3:8000/. Port 80 is the ESP32, which answers older apps this
 * way too; it has no photos, weather or prices.
 */
internal fun parseDiscoveryReply(reply: String): HttpUrl? = addressAfter(REPLY_PREFIX, reply)?.takeUnless { it.port == DEVICE_PORT }

/** "KRISHINIRNAY_DEVICE:10.1.2.3:80" -> http://10.1.2.3/ */
internal fun parseDeviceReply(reply: String): HttpUrl? = addressAfter(DEVICE_PREFIX, reply)

private fun addressAfter(prefix: String, reply: String): HttpUrl? =
    reply.trim().takeIf { it.startsWith(prefix) }?.removePrefix(prefix)
        ?.let { runCatching { "http://$it/".toHttpUrl() }.getOrNull() }

private fun Request.boardCanAnswer() = url.encodedPath.let { it == "/api/latest-sensor" || it.startsWith("/v1/irrigation") }

internal fun Request.withServer(server: HttpUrl): Request =
    newBuilder().url(url.newBuilder().scheme(server.scheme).host(server.host).port(server.port).build()).build()

// Only "couldn't reach it" — a read timeout (a slow AI answer) must not resend the request.
internal fun IOException.isConnectFailure(): Boolean =
    this is ConnectException || this is NoRouteToHostException || this is UnknownHostException ||
        (this is SocketTimeoutException && message.orEmpty().contains("connect", ignoreCase = true))

private fun HttpUrl.sameServerAs(other: HttpUrl) = host == other.host && port == other.port
