package com.krishinirnay.core.network

import android.net.ConnectivityManager
import android.net.Network
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import javax.net.SocketFactory

/**
 * Sends a connection to a local address (the ESP32, the laptop) over the network that address is on.
 *
 * On the board's own Wi-Fi there is no internet, so Android keeps mobile data as its default network and would send
 * even 192.168.4.1 there, where it never arrives. Internet addresses are left alone.
 */
class LocalNetworkSocketFactory(private val connectivity: ConnectivityManager) : SocketFactory() {

    override fun createSocket(): Socket = object : Socket() {
        override fun connect(endpoint: SocketAddress?, timeout: Int) {
            val address = (endpoint as? InetSocketAddress)?.address
            if (address != null && address.isSiteLocalAddress) runCatching { networkWith(address)?.bindSocket(this) }
            super.connect(endpoint, timeout)
        }
    }

    @Suppress("DEPRECATION") // allNetworks: the one call that lists every network without a callback
    private fun networkWith(address: InetAddress): Network? = connectivity.allNetworks.firstOrNull { network ->
        connectivity.getLinkProperties(network)?.routes.orEmpty().any { !it.isDefaultRoute && it.matches(address) }
    }

    // OkHttp only uses createSocket() above; these just complete the class.
    override fun createSocket(host: String, port: Int): Socket = createSocket().apply { connect(InetSocketAddress(host, port)) }
    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        getDefault().createSocket(host, port, localHost, localPort)
    override fun createSocket(host: InetAddress, port: Int): Socket = createSocket().apply { connect(InetSocketAddress(host, port)) }
    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
        getDefault().createSocket(address, port, localAddress, localPort)
}
