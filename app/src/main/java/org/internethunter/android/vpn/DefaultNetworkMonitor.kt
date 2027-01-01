package org.internethunter.android.vpn

import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import io.nekohasekai.libbox.InterfaceUpdateListener
import org.internethunter.android.InternetHunterApplication
import java.net.NetworkInterface

/** Supplies sing-box with the physical default interface, never the VPN's own TUN interface. */
internal object DefaultNetworkMonitor {
    @Volatile
    var defaultNetwork: Network? = null
        private set

    @Volatile
    private var listener: InterfaceUpdateListener? = null

    suspend fun start() {
        defaultNetwork = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            InternetHunterApplication.connectivity.activeNetwork?.takeUnless(::isVpn)
        } else {
            null
        }
        DefaultNetworkListener.start(this) { network ->
            defaultNetwork = network
            updateDefaultInterface(network)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            defaultNetwork = DefaultNetworkListener.get()
        }
    }

    suspend fun stop() {
        DefaultNetworkListener.stop(this)
        defaultNetwork = null
    }

    fun setListener(next: InterfaceUpdateListener?) {
        listener = next
        updateDefaultInterface(defaultNetwork)
    }

    private fun isVpn(network: Network): Boolean {
        val capabilities = InternetHunterApplication.connectivity.getNetworkCapabilities(network) ?: return true
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    private fun updateDefaultInterface(network: Network?) {
        val current = listener ?: return
        if (network == null) {
            runCatching { current.updateDefaultInterface("", -1, false, false) }
            return
        }
        val manager = InternetHunterApplication.connectivity
        val capabilities = manager.getNetworkCapabilities(network) ?: return
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
        repeat(10) {
            val linkProperties = manager.getLinkProperties(network)
            if (linkProperties == null) {
                Thread.sleep(100)
                return@repeat
            }
            val interfaceName = linkProperties.interfaceName ?: return
            val index = runCatching { NetworkInterface.getByName(interfaceName)?.index ?: -1 }.getOrDefault(-1)
            if (index >= 0) {
                runCatching { current.updateDefaultInterface(interfaceName, index, false, false) }
                return
            }
            Thread.sleep(100)
        }
    }
}
