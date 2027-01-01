package org.internethunter.android.vpn

import android.net.Network
import android.net.NetworkCapabilities
import org.internethunter.android.InternetHunterApplication
import java.net.Inet4Address
import java.net.Inet6Address

/**
 * Privacy-preserving network bucket. Excludes SSID, BSSID, IP/DNS values, location and carrier IDs.
 */
internal object NetworkSignature {
    fun current(): String {
        val connectivity = InternetHunterApplication.connectivity
        val network: Network = DefaultNetworkMonitor.defaultNetwork
            ?: connectivity.activeNetwork ?: return "unknown"
        val caps = connectivity.getNetworkCapabilities(network) ?: return "unknown"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return "unknown"
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "other"
        }
        val links = connectivity.getLinkProperties(network)?.linkAddresses
        val v4 = links?.any { it.address is Inet4Address } == true
        val v6 = links?.any { it.address is Inet6Address } == true
        val family = when { v4 && v6 -> "dual"; v6 -> "ipv6"; v4 -> "ipv4"; else -> "unknown-family" }
        val metering = if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) "unmetered" else "metered"
        return listOf(transport, metering, family).joinToString(":")
    }
}
