package org.internethunter.android.vpn

import android.annotation.TargetApi
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import org.internethunter.android.InternetHunterApplication
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.ObsoleteCoroutinesApi
import kotlinx.coroutines.channels.actor
import kotlinx.coroutines.runBlocking

/** Tracks the real default network across Wi-Fi/mobile changes without feeding the VPN TUN back to itself. */
internal object DefaultNetworkListener {
    private sealed class Message {
        class Start(val key: Any, val listener: (Network?) -> Unit) : Message()
        class Get : Message() { val result = CompletableDeferred<Network>() }
        class Stop(val key: Any) : Message()
        class Available(val network: Network) : Message()
        class CapabilitiesChanged(val network: Network) : Message()
        class Lost(val network: Network) : Message()
    }

    @OptIn(DelicateCoroutinesApi::class, ObsoleteCoroutinesApi::class)
    private val actor = GlobalScope.actor<Message>(Dispatchers.Unconfined) {
        val listeners = mutableMapOf<Any, (Network?) -> Unit>()
        val pending = mutableListOf<Message.Get>()
        var active: Network? = null
        for (message in channel) {
            when (message) {
                is Message.Start -> {
                    if (listeners.isEmpty()) register()
                    listeners[message.key] = message.listener
                    active?.let(message.listener)
                }
                is Message.Get -> {
                    val network = active
                    if (network == null) pending += message else message.result.complete(network)
                }
                is Message.Stop -> if (listeners.remove(message.key) != null && listeners.isEmpty()) {
                    active = null
                    unregister()
                }
                is Message.Available -> {
                    active = message.network
                    pending.forEach { it.result.complete(message.network) }
                    pending.clear()
                    listeners.values.forEach { it(active) }
                }
                is Message.CapabilitiesChanged -> if (active == message.network) {
                    listeners.values.forEach { it(active) }
                }
                is Message.Lost -> if (active == message.network) {
                    active = null
                    listeners.values.forEach { it(null) }
                }
            }
        }
    }

    suspend fun start(key: Any, listener: (Network?) -> Unit) {
        actor.send(Message.Start(key, listener))
    }

    suspend fun get(): Network = if (fallback) {
        @TargetApi(23)
        InternetHunterApplication.connectivity.activeNetwork ?: error("Default network is unavailable")
    } else {
        Message.Get().also { actor.send(it) }.result.await()
    }

    suspend fun stop(key: Any) { actor.send(Message.Stop(key)) }

    private object Callback : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = runBlocking { actor.send(Message.Available(network)) }
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            runBlocking { actor.send(Message.CapabilitiesChanged(network)) }
        }
        override fun onLost(network: Network) = runBlocking { actor.send(Message.Lost(network)) }
    }

    @Volatile private var fallback = false
    private val request = NetworkRequest.Builder().apply {
        addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
        if (Build.VERSION.SDK_INT == 26) {
            removeCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            removeCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
        }
    }.build()
    private val callbackHandler by lazy {
        Handler(HandlerThread("internet-hunter-network-callback").apply { start() }.looper)
    }

    private fun register() {
        val manager = InternetHunterApplication.connectivity
        when {
            Build.VERSION.SDK_INT >= 31 -> manager.registerBestMatchingNetworkCallback(request, Callback, callbackHandler)
            Build.VERSION.SDK_INT >= 28 -> manager.requestNetwork(request, Callback, callbackHandler)
            Build.VERSION.SDK_INT >= 26 -> manager.registerDefaultNetworkCallback(Callback, callbackHandler)
            else -> try {
                fallback = false
                manager.requestNetwork(request, Callback)
            } catch (_: RuntimeException) {
                fallback = true
            }
        }
    }

    private fun unregister() {
        runCatching { InternetHunterApplication.connectivity.unregisterNetworkCallback(Callback) }
    }
}
