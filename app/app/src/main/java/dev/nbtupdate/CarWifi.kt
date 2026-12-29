package dev.nbtupdate

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Handler
import android.os.Looper
import android.os.PatternMatcher
import android.os.SystemClock
import java.net.Inet4Address
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Android asks the user once per request and gives up after this long: the network of a restarted unit takes a while. */
private const val ASK_FOR = 90_000

/** A network that went away is most likely a restart, and the head unit needs about half a minute for it. */
private const val AFTER_LOSS = 30_000L

/** Time for a Wi-Fi the phone is on already to show itself, before Android is asked for one. */
private const val FIRST_LOOK = 1_500L

/**
 * The car's own Wi-Fi as the phone's link. Like the cable, it takes the whole process with it, so Python's sockets use it
 * although it has no internet. With Bluetooth on nothing is asked for: the car would start Android Auto over this network
 * and close the port to the head unit.
 */
fun carWifiLink(context: Context, wifi: WifiNetwork): Flow<Link> = callbackFlow {
    val (ssid, key, named) = wifi
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val main = Handler(Looper.getMainLooper())
    var current: Network? = null
    var address: String? = null
    var asked: ConnectivityManager.NetworkCallback? = null
    var refused = false
    var askAt = SystemClock.elapsedRealtime() + FIRST_LOOK

    fun report() {
        val ip = address
        trySend(
            when {
                bluetoothOn(context) -> Link.BluetoothOn
                ip != null && !connectivity.bindProcessToNetwork(current) -> Link.Blocked
                ip != null -> Link.Address(ip)
                refused -> Link.Refused
                else -> Link.Joining
            },
        )
    }

    fun took(network: Network, link: LinkProperties) {
        val ip = link.linkAddresses.map { it.address }.filterIsInstance<Inet4Address>()
            .firstNotNullOfOrNull { it.hostAddress?.takeIf { ip -> ip.startsWith(CAR_WIFI) } } ?: return
        current = network
        address = ip
        report()
    }

    fun lost(network: Network) {
        if (network != current) return
        connectivity.bindProcessToNetwork(null)
        current = null
        address = null
        // The old request stays without a network for good
        asked?.let(connectivity::unregisterNetworkCallback)
        asked = null
        askAt = SystemClock.elapsedRealtime() + AFTER_LOSS
        report()
    }

    fun ask() {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) = took(network, link)
            override fun onLost(network: Network) = lost(network)

            /** Declined, not found in time, or the network did not let the phone in. */
            override fun onUnavailable() {
                asked = null
                refused = true
                report()
            }
        }
        val network = WifiNetworkSpecifier.Builder().setWpa2Passphrase(key).apply {
            // With only the beginning of the name Android lets the user choose
            if (named) setSsid(ssid) else setSsidPattern(PatternMatcher(ssid, PatternMatcher.PATTERN_PREFIX))
        }.build()
        connectivity.requestNetwork(
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(network).build(),
            callback, main, ASK_FOR,
        )
        asked = callback
    }

    // The user may have joined the network in Android's settings
    val seen = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) = took(network, link)
        override fun onLost(network: Network) = lost(network)
    }
    // When the user types a network name and key, require Android to confirm that specific network.
    if (!wifi.requestOnly) connectivity.registerNetworkCallback(
        NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), seen, main,
    )
    launch {
        while (isActive) {
            val free = ssid.isNotEmpty() && address == null && asked == null && !refused && !bluetoothOn(context)
            if (free && SystemClock.elapsedRealtime() >= askAt) {
                try {
                    ask()
                } catch (_: IllegalArgumentException) {
                    refused = true
                } catch (_: SecurityException) {
                    refused = true
                }
            }
            report()
            delay(500)
        }
    }
    awaitClose {
        if (!wifi.requestOnly) connectivity.unregisterNetworkCallback(seen)
        asked?.let(connectivity::unregisterNetworkCallback)
        connectivity.bindProcessToNetwork(null)
    }
}.distinctUntilChanged()

/** What the phone needs to come in without the cable. Only this app can read it: allowBackup is off. */
class AccessStore(context: Context) {
    private val saved = context.getSharedPreferences("access", Context.MODE_PRIVATE)

    fun load(): WifiAccess? = saved.getString("wifi", null)?.let { WifiAccess.from(JSONObject(it)) }

    fun save(access: WifiAccess?) = saved.edit().putString("wifi", access?.json()?.toString()).apply()
}
