package dev.nbtupdate

import android.content.Context
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The phone's Ethernet link. While it is up, the whole process uses it: Python's sockets too leave through the cable,
 * even with Wi-Fi or mobile data on.
 */
fun ethernetLink(context: Context): Flow<Link> = callbackFlow {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val usb = context.getSystemService(UsbManager::class.java)
    var current: Network? = null
    var address: String? = null
    var sharing = false

    fun report() {
        val ip = address
        trySend(
            when {
                // Refused while a VPN that allows no exceptions is on
                ip != null && !connectivity.bindProcessToNetwork(current) -> Link.Blocked
                ip != null -> Link.Address(ip)
                sharing -> Link.Sharing
                usb.deviceList.isNotEmpty() -> Link.Adapter
                else -> Link.None
            },
        )
    }

    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) {
            current = network
            address = link.linkAddresses.map { it.address }.filterIsInstance<Inet4Address>().firstOrNull()?.hostAddress
            report()
        }

        override fun onLost(network: Network) {
            connectivity.bindProcessToNetwork(null)
            current = null
            address = null
            report()
        }
    }
    // A request, not only a callback: Android drops an Ethernet network without internet when nobody asks for it
    connectivity.requestNetwork(
        NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET).build(), callback,
        Handler(Looper.getMainLooper()),
    )
    // Nothing announces an adapter that has no network, so look for it
    launch {
        var before = false
        while (isActive) {
            // Seen twice: an address may appear a moment before its network does
            val now = ethernetHasAddress()
            sharing = now && before
            before = now
            report()
            delay(2_000)
        }
    }
    awaitClose {
        connectivity.unregisterNetworkCallback(callback)
        connectivity.bindProcessToNetwork(null)
    }
}.distinctUntilChanged()

private fun ethernetHasAddress() = try {
    NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty().any { port ->
        port.name.startsWith("eth") && port.inetAddresses.asSequence().any { it is Inet4Address }
    }
} catch (_: SocketException) {
    false
}
