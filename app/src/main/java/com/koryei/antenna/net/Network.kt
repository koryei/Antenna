package com.koryei.antenna.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

fun isOnline(context: Context): Boolean =
    context.getSystemService(ConnectivityManager::class.java).activeNetwork != null

/** This device's IPv4 address on the home network, or null if it has none. */
fun localAddress(context: Context): InetAddress? {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val properties = manager.getLinkProperties(manager.activeNetwork ?: return null) ?: return null
    return properties.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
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
