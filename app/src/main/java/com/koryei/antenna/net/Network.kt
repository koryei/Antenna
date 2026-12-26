package com.koryei.antenna.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

fun isOnline(context: Context): Boolean =
    context.getSystemService(ConnectivityManager::class.java).activeNetwork != null

/** One of the device's networks, as far as choosing an address for a phone goes. */
internal class Lan(val vpn: Boolean, val atHome: Boolean, val active: Boolean, val addresses: List<InetAddress>)

/**
 * The address a phone on the same network can open. A VPN is often the active network and its
 * address is private too, but nothing at home can reach it.
 */
internal fun addressAtHome(networks: List<Lan>): InetAddress? = networks
    .filterNot { it.vpn }
    .sortedWith(compareByDescending<Lan> { it.atHome }.thenByDescending { it.active })
    .firstNotNullOfOrNull { network -> network.addresses.firstOrNull { it is Inet4Address && it.isSiteLocalAddress } }

/** This device's IPv4 address on the home network, or null if it has none. */
@Suppress("DEPRECATION") // The newer way is a callback that has to be kept running to answer this once.
fun localAddress(context: Context): InetAddress? {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val networks = manager.allNetworks.mapNotNull { network ->
        val can = manager.getNetworkCapabilities(network) ?: return@mapNotNull null
        Lan(
            vpn = can.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
            atHome = can.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                can.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
            active = network == manager.activeNetwork,
            addresses = manager.getLinkProperties(network)?.linkAddresses?.map { it.address }.orEmpty(),
        )
    }
    return addressAtHome(networks)
}

/** Returns as soon as the device has a network, at once if it already does. Sends no traffic. */
suspend fun awaitNetwork(context: Context) = suspendCancellableCoroutine { waiting ->
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val done = AtomicBoolean(false)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (done.compareAndSet(false, true)) {
                manager.unregisterNetworkCallback(this)
                waiting.resume(Unit)
            }
        }
    }
    manager.registerDefaultNetworkCallback(callback)
    waiting.invokeOnCancellation {
        if (done.compareAndSet(false, true)) manager.unregisterNetworkCallback(callback)
    }
}
