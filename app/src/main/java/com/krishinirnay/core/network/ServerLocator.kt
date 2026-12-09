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

/**
 * Where the KrishiNirnay server is. Requests start at the build's base URL
 * (127.0.0.1 through `adb reverse` over USB). When that can't be reached, the
 * phone asks the local network exactly like the ESP32 does — a UDP broadcast
 * on port 4210 that the laptop answers with its current IP — so the app keeps
 * working over Wi-Fi without the USB cable, even after the hotspot hands the
 * laptop a new address.
 */
@Singleton
class ServerLocator @Inject constructor() {

    private val default = BuildConfig.SERVER_BASE_URL.toHttpUrl()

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

    private fun discover(): HttpUrl? = runCatching {
        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.soTimeout = DISCOVERY_WAIT_MS
            val message = DISCOVERY_MESSAGE.toByteArray()
            for (address in broadcastAddresses()) {
                runCatching { socket.send(DatagramPacket(message, message.size, address, DISCOVERY_PORT)) }
            }
            val buffer = ByteArray(128)
            val deadline = System.currentTimeMillis() + DISCOVERY_WAIT_MS
            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet) // throws SocketTimeoutException when nothing answers
                parseDiscoveryReply(String(packet.data, 0, packet.length))?.let { return it }
            }
            null
        }
    }.getOrNull()

    // Every interface's own broadcast address: works whether the phone is a
    // Wi-Fi client or is itself the hotspot the laptop joined.
    private fun broadcastAddresses(): List<InetAddress> =
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.interfaceAddresses }
            .mapNotNull { it.broadcast } + InetAddress.getByName("255.255.255.255")
}

/** Sends every request to [ServerLocator.current]; on a connection failure, finds the server again and retries once. */
class ServerRedirectInterceptor(private val locator: ServerLocator) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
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

/** "KRISHINIRNAY_SERVER:10.1.2.3:8000" -> http://10.1.2.3:8000/ */
internal fun parseDiscoveryReply(reply: String): HttpUrl? =
    reply.trim().removePrefix(REPLY_PREFIX).takeIf { reply.trim().startsWith(REPLY_PREFIX) }
        ?.let { runCatching { "http://$it/".toHttpUrl() }.getOrNull() }

internal fun Request.withServer(server: HttpUrl): Request =
    newBuilder().url(url.newBuilder().scheme(server.scheme).host(server.host).port(server.port).build()).build()

// Only "couldn't reach it" — a read timeout (a slow AI answer) must not resend the request.
internal fun IOException.isConnectFailure(): Boolean =
    this is ConnectException || this is NoRouteToHostException || this is UnknownHostException ||
        (this is SocketTimeoutException && message.orEmpty().contains("connect", ignoreCase = true))

private fun HttpUrl.sameServerAs(other: HttpUrl) = host == other.host && port == other.port
