package org.internethunter.android.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager.NameNotFoundException
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.NetworkCapabilities
import android.net.ProxyInfo
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.OsConstants
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import io.nekohasekai.libbox.BridgeOptions
import io.nekohasekai.libbox.BridgeSession
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.ConnectionOwner
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.NeighborUpdateListener
import io.nekohasekai.libbox.NetworkInterface as LibboxNetworkInterface
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.Notification as BoxNotification
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.PlatformUser
import io.nekohasekai.libbox.ShellSession
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.internethunter.android.InternetHunterApplication
import org.internethunter.android.MainActivity
import org.internethunter.android.R
import org.internethunter.android.core.FailoverCoordinator
import org.internethunter.android.core.AdaptiveRouteMemory
import org.internethunter.android.health.ConnectivityProbe
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.InterfaceAddress
import java.net.NetworkInterface

/** Android VPN adapter for the pinned, stable libbox 1.14.13 API. */
class HunterVpnService : VpnService(), PlatformInterface, CommandServerHandler {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var commandServer: CommandServer? = null
    private var tunDescriptor: ParcelFileDescriptor? = null
    private var connectionJob: Job? = null
    private var monitorJob: Job? = null
    private var activeProfile: String? = null
    private var systemProxyAvailable = false
    private var systemProxyEnabled = false
    private val store by lazy { (application as InternetHunterApplication).profileStore }
    private val preferences by lazy { getSharedPreferences(PREFS_RUNTIME, MODE_PRIVATE) }
    private val adaptiveRouteMemory by lazy {
        val memoryPrefs = getSharedPreferences("internet_hunter_route_memory", MODE_PRIVATE)
        AdaptiveRouteMemory(
            loadJson = { memoryPrefs.getString("route_health_v1", null) },
            saveJson = { value -> memoryPrefs.edit().putString("route_health_v1", value).apply() },
        )
    }

    override fun onBind(intent: Intent): IBinder? {
        val binder = super.onBind(intent)
        return binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("در حال آماده‌سازی"))
        when (intent?.action) {
            ACTION_DISCONNECT -> stopTunnel()
            ACTION_CONNECT -> {
                val id = intent.getStringExtra(EXTRA_PROFILE_ID)
                if (id.isNullOrBlank()) {
                    publish(false, null, "پروفایلی انتخاب نشده است")
                    stopSelf(startId)
                } else {
                    connectionJob?.cancel()
                    connectionJob = serviceScope.launch { connect(id, startId) }
                }
            }
            else -> {
                publish(false, null, "درخواست اتصال نامعتبر است")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun connect(profileId: String, startId: Int) {
        monitorJob?.cancel()
        monitorJob = null
        try {
            val record = store.list().firstOrNull { it.id == profileId }
                ?: throw IllegalArgumentException("پروفایل پیدا نشد")
            val config = store.readConfig(profileId)
            publish(false, profileId, "در حال راه‌اندازی تونل")
            ensureEngine()
            DefaultNetworkMonitor.start()
            checkNotNull(commandServer).startOrReloadService(config, newOverrideOptions())
            activeProfile = profileId

            val firstProbe = ConnectivityProbe.check()
            if (firstProbe.connected) {
                publish(true, profileId, "اتصال اینترنت تأیید شد", firstProbe.latencyMs)
            } else {
                publish(false, profileId, "تونل شروع شد؛ اینترنت هنوز تأیید نشده است")
            }
            updateNotification(if (firstProbe.connected) "متصل · ${record.name}" else "در حال آزمایش مسیر")
            startMonitor(profileId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Tunnel start failed", error)
            stopEngine()
            publish(false, null, "اتصال برقرار نشد؛ کانفیگ یا دسترسی شبکه را بررسی کنید")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
    }

    private fun newOverrideOptions(): OverrideOptions = OverrideOptions().apply {
        autoRedirect = false // Root-only redirection is intentionally disabled.
        includePackage = LibboxStringArray(emptyList<String>().iterator())
        excludePackage = LibboxStringArray(emptyList<String>().iterator())
    }

    private suspend fun ensureEngine() {
        if (commandServer != null) return
        withContext(Dispatchers.IO) {
            (application as InternetHunterApplication).ensureLibboxInitialized()
        }
        val server = CommandServer(this, this)
        try {
            server.start()
        } catch (error: Throwable) {
            runCatching { server.close() }
            throw error
        }
        commandServer = server
    }

    private fun startMonitor(initialId: String) {
        monitorJob?.cancel()
        val coordinator = FailoverCoordinator(
            switchTo = { candidate ->
                try {
                    val json = store.readConfig(candidate.id)
                    checkNotNull(commandServer).startOrReloadService(json, newOverrideOptions())
                    activeProfile = candidate.id
                    true
                } catch (error: Exception) {
                    Log.w(TAG, "Could not switch to backup profile", error)
                    false
                }
            },
            candidates = { store.list() },
            routeMemory = adaptiveRouteMemory,
            networkKey = { NetworkSignature.current() },
            publish = { state ->
                if (state.isConnected) activeProfile = state.activeProfileId
                publish(state.isConnected, state.activeProfileId, state.message, state.latencyMs)
                updateNotification(if (state.isConnected) "متصل" else "در حال بازیابی اتصال")
            },
        )
        coordinator.setActive(initialId)
        monitorJob = serviceScope.launch {
            while (isActive) {
                delay(MONITOR_INTERVAL_MS)
                val healthy = coordinator.verifyActive()
                if (!healthy) coordinator.recover()
            }
        }
    }

    private fun stopTunnel() {
        connectionJob?.cancel()
        connectionJob = null
        monitorJob?.cancel()
        monitorJob = null
        serviceScope.launch {
            stopEngine()
            publish(false, null, "اتصال قطع شد")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun stopEngine() {
        monitorJob?.cancel()
        monitorJob = null
        val server = commandServer
        commandServer = null
        if (server != null) {
            runCatching { server.closeService() }
            runCatching { server.close() }
        }
        runCatching { tunDescriptor?.close() }
        tunDescriptor = null
        activeProfile = null
        DefaultNetworkMonitor.setListener(null)
        runCatching {
            runBlocking(Dispatchers.IO) { DefaultNetworkMonitor.stop() }
        }
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        connectionJob?.cancel()
        connectionJob = null
        monitorJob?.cancel()
        stopEngine()
        serviceScope.cancel()
        runCatching { tunDescriptor?.close() }
        super.onDestroy()
    }

    private fun publish(connected: Boolean, profileId: String?, message: String, latencyMs: Long? = null) {
        preferences.edit()
            .putBoolean(KEY_CONNECTED, connected)
            .putString(KEY_PROFILE_ID, profileId)
            .putString(KEY_MESSAGE, message)
            .putLong(KEY_LATENCY, latencyMs ?: -1L)
            .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            .apply()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService<NotificationManager>()?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Internet Hunter connection", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private fun buildNotification(text: String): Notification {
        val openApp = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_hunter_status)
            .setContentTitle("Internet Hunter")
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService<NotificationManager>()?.notify(NOTIFICATION_ID, buildNotification(text))
    }

    // --- Stable libbox 1.14.13 PlatformInterface ---
    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true

    override fun autoDetectInterfaceControl(fd: Int) {
        if (!protect(fd)) error("Could not protect the engine socket from VPN routing")
    }

    override fun openTun(options: TunOptions): Int {
        check(VpnService.prepare(this) == null) { "VPN permission has not been granted" }
        val builder = Builder().setSession("Internet Hunter").setMtu(options.mtu)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)

        val inet4Address = options.inet4Address
        while (inet4Address.hasNext()) {
            val prefix = inet4Address.next()
            builder.addAddress(prefix.address(), prefix.prefix())
        }
        val inet6Address = options.inet6Address
        while (inet6Address.hasNext()) {
            val prefix = inet6Address.next()
            builder.addAddress(prefix.address(), prefix.prefix())
        }

        if (options.autoRoute) {
            if (options.dnsMode.value != Libbox.DNSModeDisabled) {
                val dnsServers = options.dnsServerAddress
                while (dnsServers.hasNext()) builder.addDnsServer(dnsServers.next())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val v4Routes = options.inet4RouteAddress
                if (v4Routes.hasNext()) {
                    while (v4Routes.hasNext()) builder.addRoute(v4Routes.next().toIpPrefix())
                } else if (options.inet4Address.hasNext()) {
                    builder.addRoute("0.0.0.0", 0)
                }
                val v6Routes = options.inet6RouteAddress
                if (v6Routes.hasNext()) {
                    while (v6Routes.hasNext()) builder.addRoute(v6Routes.next().toIpPrefix())
                } else if (options.inet6Address.hasNext()) {
                    builder.addRoute("::", 0)
                }
                val v4Excludes = options.inet4RouteExcludeAddress
                while (v4Excludes.hasNext()) builder.excludeRoute(v4Excludes.next().toIpPrefix())
                val v6Excludes = options.inet6RouteExcludeAddress
                while (v6Excludes.hasNext()) builder.excludeRoute(v6Excludes.next().toIpPrefix())
            } else {
                val v4Routes = options.inet4RouteRange
                while (v4Routes.hasNext()) {
                    val prefix = v4Routes.next()
                    builder.addRoute(prefix.address(), prefix.prefix())
                }
                val v6Routes = options.inet6RouteRange
                while (v6Routes.hasNext()) {
                    val prefix = v6Routes.next()
                    builder.addRoute(prefix.address(), prefix.prefix())
                }
            }
            val included = options.includePackage
            while (included.hasNext()) {
                val packageName = included.next()
                try {
                    builder.addAllowedApplication(packageName)
                } catch (error: NameNotFoundException) {
                    Log.w(TAG, "Requested include package is not installed", error)
                }
            }
            val excluded = options.excludePackage
            while (excluded.hasNext()) {
                val packageName = excluded.next()
                try {
                    builder.addDisallowedApplication(packageName)
                } catch (error: NameNotFoundException) {
                    Log.w(TAG, "Requested exclude package is not installed", error)
                }
            }
        }

        if (options.isHTTPProxyEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            systemProxyAvailable = true
            if (systemProxyEnabled) {
                builder.setHttpProxy(
                    ProxyInfo.buildDirectProxy(
                        options.httpProxyServer,
                        options.httpProxyServerPort,
                        options.httpProxyBypassDomain.toList(),
                    ),
                )
            }
        } else {
            systemProxyAvailable = false
            systemProxyEnabled = false
        }

        val oldDescriptor = tunDescriptor
        val descriptor = builder.establish() ?: error("Android declined to establish the VPN interface")
        tunDescriptor = descriptor
        runCatching { oldDescriptor?.close() }
        return descriptor.fd
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun io.nekohasekai.libbox.RoutePrefix.toIpPrefix(): IpPrefix =
        IpPrefix(InetAddress.getByName(address()), prefix())

    override fun findConnectionOwner(
        ipProtocol: Int,
        sourceAddress: String,
        sourcePort: Int,
        destinationAddress: String,
        destinationPort: Int,
    ): ConnectionOwner {
        val manager = getSystemService<ConnectivityManager>() ?: error("Connectivity service is unavailable")
        val owner = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uid = manager.getConnectionOwnerUid(
                ipProtocol,
                InetSocketAddress(sourceAddress, sourcePort),
                InetSocketAddress(destinationAddress, destinationPort),
            )
            check(uid != Process.INVALID_UID) { "Connection owner was not found" }
            ConnectionOwner().apply { userId = uid }
        } else {
            Libbox.findConnectionOwner(ipProtocol, sourceAddress, sourcePort, destinationAddress, destinationPort)
        }
        val packages = packageManager.getPackagesForUid(owner.userId)?.toList().orEmpty()
        owner.userName = packages.firstOrNull() ?: ""
        owner.setAndroidPackageNames(LibboxStringArray(packages.iterator()))
        return owner
    }

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        DefaultNetworkMonitor.setListener(listener)
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        DefaultNetworkMonitor.setListener(null)
    }

    override fun getInterfaces(): NetworkInterfaceIterator {
        val manager = getSystemService<ConnectivityManager>() ?: return LibboxNetworkInterfaceArray(emptyList<LibboxNetworkInterface>().iterator())
        val deviceInterfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        val found = mutableListOf<LibboxNetworkInterface>()
        for (network in manager.allNetworks) {
            val links = manager.getLinkProperties(network) ?: continue
            val capabilities = manager.getNetworkCapabilities(network) ?: continue
            val name = links.interfaceName ?: continue
            val device = deviceInterfaces.firstOrNull { it.name == name } ?: continue
            val item = LibboxNetworkInterface().apply {
                this.name = name
                this.index = device.index
                this.mtu = runCatching { device.mtu }.getOrDefault(0)
                this.type = when {
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Libbox.InterfaceTypeWIFI
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Libbox.InterfaceTypeCellular
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Libbox.InterfaceTypeEthernet
                    else -> Libbox.InterfaceTypeOther
                }
                this.addresses = LibboxStringArray(device.interfaceAddresses.map { it.toPrefix() }.iterator())
                this.dnsServer = LibboxStringArray(links.dnsServers.mapNotNull { it.hostAddress }.iterator())
                this.gateway = LibboxStringArray(
                    links.routes.filter { it.destination.prefixLength == 0 }
                        .mapNotNull { it.gateway }.filterNot { it.isAnyLocalAddress }
                        .mapNotNull { it.hostAddress }.iterator(),
                )
                var flags = 0
                if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    flags = OsConstants.IFF_UP or OsConstants.IFF_RUNNING
                }
                if (device.isLoopback) flags = flags or OsConstants.IFF_LOOPBACK
                if (device.isPointToPoint) flags = flags or OsConstants.IFF_POINTOPOINT
                if (device.supportsMulticast()) flags = flags or OsConstants.IFF_MULTICAST
                this.flags = flags
                this.metered = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            }
            found += item
        }
        return LibboxNetworkInterfaceArray(found.iterator())
    }

    override fun underNetworkExtension(): Boolean = false
    override fun underAppStore(): Boolean = false
    override fun includeAllNetworks(): Boolean = false
    override fun readWIFIState(): WIFIState? = null
    override fun clearDNSCache() = Unit
    override fun localDNSTransport(): LocalDNSTransport? = null
    override fun sendNotification(notification: BoxNotification) = Unit
    override fun cancelNotification(identifier: String, typeID: Int) = Unit
    override fun startNeighborMonitor(listener: NeighborUpdateListener?) = Unit
    override fun closeNeighborMonitor(listener: NeighborUpdateListener?) = Unit
    override fun registerMyInterface(name: String?) = Unit

    // Privileged shell, bridge, and SFTP hooks are intentionally unavailable; no root access is requested.
    override fun usePlatformShell(): Boolean = false
    override fun checkPlatformShell() = error("Root shell integration is disabled")
    override fun openShellSession(user: PlatformUser?, command: String?, environ: StringIterator?, term: String?, rows: Int, cols: Int): ShellSession =
        error("Root shell integration is disabled")
    override fun lookupUser(username: String?): PlatformUser = error("User lookup is unsupported without root")
    override fun lookupSFTPServer(): String = error("SFTP integration is disabled")
    override fun readSystemSSHHostKey(): String = error("SSH integration is disabled")
    override fun tailscaleHostname(): String = "${Build.MANUFACTURER} ${Build.MODEL}"
    override fun usePlatformBridge(): Boolean = false
    override fun createBridge(options: BridgeOptions?): BridgeSession = error("Root bridge integration is disabled")

    // --- CommandServerHandler ---
    override fun serviceStop() = stopTunnel()

    override fun serviceReload() {
        val id = activeProfile ?: return
        serviceScope.launch {
            runCatching {
                commandServer?.startOrReloadService(store.readConfig(id), newOverrideOptions())
            }.onFailure { publish(false, id, "بارگذاری مجدد ناموفق بود") }
        }
    }

    override fun getSystemProxyStatus(): SystemProxyStatus? = SystemProxyStatus().apply {
        available = systemProxyAvailable
        enabled = systemProxyEnabled
    }

    override fun setSystemProxyEnabled(isEnabled: Boolean) {
        systemProxyEnabled = isEnabled && systemProxyAvailable
        serviceReload()
    }

    override fun triggerNativeCrash() = Unit
    override fun writeDebugMessage(message: String?) { Log.d(TAG, message.orEmpty()) }
    override fun connectSSHAgent(): Int = -1

    private fun InterfaceAddress.toPrefix(): String = if (address is Inet6Address) {
        "${Inet6Address.getByAddress(address.address).hostAddress}/$networkPrefixLength"
    } else {
        "${address.hostAddress}/$networkPrefixLength"
    }

    private fun StringIterator.toList(): List<String> = buildList {
        while (hasNext()) add(next())
    }

    companion object {
        const val ACTION_CONNECT = "org.internethunter.android.CONNECT"
        const val ACTION_DISCONNECT = "org.internethunter.android.DISCONNECT"
        const val EXTRA_PROFILE_ID = "profile_id"
        const val PREFS_RUNTIME = "internet_hunter_runtime"
        const val KEY_CONNECTED = "connected"
        const val KEY_PROFILE_ID = "profile_id"
        const val KEY_MESSAGE = "message"
        const val KEY_LATENCY = "latency_ms"
        const val KEY_UPDATED_AT = "updated_at"
        private const val TAG = "InternetHunterVPN"
        private const val CHANNEL_ID = "internet_hunter_vpn"
        private const val NOTIFICATION_ID = 41
        private const val MONITOR_INTERVAL_MS = 12_000L
    }
}

private class LibboxStringArray(private val iterator: Iterator<String>) : StringIterator {
    override fun len(): Int = 0 // The stable core consumes this as an iterator.
    override fun hasNext(): Boolean = iterator.hasNext()
    override fun next(): String = iterator.next()
}

private class LibboxNetworkInterfaceArray(
    private val iterator: Iterator<LibboxNetworkInterface>,
) : NetworkInterfaceIterator {
    override fun hasNext(): Boolean = iterator.hasNext()
    override fun next(): LibboxNetworkInterface = iterator.next()
}
