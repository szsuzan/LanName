package com.lanname.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo as ForegroundServiceInfo
import android.graphics.drawable.Icon
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.system.Os
import android.system.OsConstants
import androidx.core.app.ServiceCompat
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo
import javax.jmdns.impl.DNSOutgoing
import javax.jmdns.impl.JmDNSImpl
import javax.jmdns.impl.ServiceInfoImpl
import javax.jmdns.impl.constants.DNSConstants
import javax.jmdns.impl.constants.DNSRecordClass

class MdnsService : Service() {
    private data class NetworkAddresses(
        val interfaceName: String?,
        val ipv4: Inet4Address?,
        val ipv6: Inet6Address?,
        val isLan: Boolean,
    )

    private data class Published(
        val config: AdvertiseConfig,
        val actualName: String,
        val instances: List<JmDNS>,
        val interfaceName: String?,
        val ipv4: Inet4Address?,
        val ipv6: Inet6Address?,
        val services: List<MdnsRuntime.ServiceSummary>,
        val message: String?,
    )

    private val worker = Executors.newSingleThreadExecutor()
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "mdns-conflict-check").apply { isDaemon = true }
    }
    private val lock = Any()
    private var published: Published? = null

    @Volatile
    private var requested: AdvertiseConfig? = null

    @Volatile
    private var resetOnNextSync = false
    private var multicastLock: WifiManager.MulticastLock? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var callbackRegistered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            MdnsRuntime.log("Network available: $network")
            refresh(resetOnNextSync)
        }

        override fun onLost(network: Network) {
            MdnsRuntime.log("Network lost: $network")
            resetOnNextSync = true
            refresh(true)
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            MdnsRuntime.log("Network link properties changed: $network")
            refresh(false)
        }
    }

    override fun onCreate() {
        super.onCreate()
        serviceInstance = this
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            HostnameStore.setEnabled(this, false)
            stopAdvertising()
            return START_NOT_STICKY
        }
        if (!HostnameStore.isEnabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val config = HostnameStore.config(this)
        requested = config
        MdnsRuntime.update(MdnsRuntime.Status(MdnsRuntime.Phase.STARTING, config.hostname))
        MdnsRuntime.log("Starting advertising ${displayName(config.hostname)}")
        val started = foreground(
            notification(
                title = getString(R.string.notification_starting, displayName(config.hostname)),
                text = getString(R.string.status_starting_subtitle)
            )
        )
        if (!started) {
            MdnsRuntime.update(
                MdnsRuntime.Status(
                    phase = MdnsRuntime.Phase.ERROR,
                    hostname = config.hostname,
                    message = getString(R.string.start_failed),
                )
            )
            stopSelf()
            return START_NOT_STICKY
        }
        registerNetworkCallback()
        execute { sync(force = false) }
        return START_STICKY
    }

    private fun sync(force: Boolean) {
        synchronized(lock) {
            val config = requested ?: return
            val net = defaultNetworkAddresses()
            val current = published
            val allowed = !config.lanOnly || net.isLan
            val advertisedIpv6 = if (config.ipv6Enabled) net.ipv6 else null
            val hasAddress = net.ipv4 != null || advertisedIpv6 != null

            if (!allowed || !hasAddress) {
                resetOnNextSync = false
                HeartbeatReceiver.cancel(this)
                unpublishLocked()
                val reason = if (!allowed) {
                    "Paused: active network is not Wi-Fi or Ethernet (LAN-only is on)"
                } else {
                    "Waiting for an address on the default network (IPv4, or IPv6 when enabled)"
                }
                MdnsRuntime.update(
                    MdnsRuntime.Status(
                        phase = MdnsRuntime.Phase.WAITING,
                        hostname = config.hostname,
                        interfaceName = net.interfaceName,
                        message = reason,
                    )
                )
                MdnsRuntime.log(reason)
                updateNotification(
                    getString(R.string.notification_title, displayName(config.hostname)),
                    if (!allowed) getString(R.string.status_waiting_subtitle) else getString(R.string.notification_waiting)
                )
                return
            }

            if (!force && current != null && current.config == config &&
                current.interfaceName == net.interfaceName &&
                current.ipv4 == net.ipv4 && current.ipv6 == advertisedIpv6
            ) {
                resetOnNextSync = false
                return
            }
            resetOnNextSync = false

            unpublishLocked()
            acquireMulticastLock()
            acquireWakeLock(config.keepAwake)

            val instances = mutableListOf<JmDNS>()
            var summaries = emptyList<MdnsRuntime.ServiceSummary>()
            var actualName = config.hostname
            val errors = mutableListOf<String>()

            val candidates = buildList {
                net.ipv4?.let { add("IPv4" to it) }
                advertisedIpv6?.let { add("IPv6" to it) }
            }
            for ((family, address) in candidates) {
                try {
                    val dns = JmDNS.create(address, config.hostname)
                    try {
                        scopeIpv6Group(dns, address, net.interfaceName?.let { NetworkInterface.getByName(it) })
                        val infos = buildServices(config)
                        infos.forEach { dns.registerService(it) }
                        if (instances.isEmpty()) {
                            summaries = infos.map {
                                MdnsRuntime.ServiceSummary(
                                    type = it.type.removeSuffix(".local.").removeSuffix("."),
                                    name = it.name,
                                    port = it.port,
                                )
                            }
                            actualName = labelFromJmdnsName(dns.hostName) ?: config.hostname
                        }
                        instances += dns
                        MdnsRuntime.log(
                            "$family mDNS bound to ${address.hostAddress} on ${net.interfaceName ?: "default interface"}"
                        )
                    } catch (e: Exception) {
                        closeQuietly(dns)
                        throw e
                    }
                } catch (e: Exception) {
                    val error = "$family registration failed: ${e.message ?: e.javaClass.simpleName}"
                    errors += error
                    MdnsRuntime.log(error)
                }
            }

            if (instances.isEmpty()) {
                HeartbeatReceiver.cancel(this)
                releaseMulticastLock()
                releaseWakeLock()
                val error = errors.joinToString("; ").ifEmpty { "No mDNS instance could be created" }
                MdnsRuntime.update(
                    MdnsRuntime.Status(
                        phase = MdnsRuntime.Phase.ERROR,
                        hostname = config.hostname,
                        interfaceName = net.interfaceName,
                        message = error,
                    )
                )
                updateNotification(
                    getString(R.string.notification_title, displayName(config.hostname)),
                    getString(R.string.notification_error)
                )
                return
            }

            if (requested != config) {
                closeInstances(instances)
                releaseMulticastLock()
                releaseWakeLock()
                return
            }

            val entry = Published(
                config = config,
                actualName = actualName,
                instances = instances,
                interfaceName = net.interfaceName,
                ipv4 = net.ipv4,
                ipv6 = advertisedIpv6,
                services = summaries,
                message = errors.joinToString("; ").ifEmpty { null },
            )
            published = entry
            if (actualName != config.hostname) {
                MdnsRuntime.log(
                    "Hostname conflict: advertising ${displayName(actualName)} instead of ${displayName(config.hostname)}"
                )
            }
            publishLiveLocked(entry)
            HeartbeatReceiver.schedule(this)
            scheduleConflictCheck(instances, config)
        }
    }

    private fun scheduleConflictCheck(instances: List<JmDNS>, config: AdvertiseConfig) {
        try {
            scheduler.schedule({
                synchronized(lock) {
                    val current = published ?: return@schedule
                    if (current.config != config || current.instances !== instances) return@schedule
                    val actual = instances.mapNotNull { labelFromJmdnsName(it.hostName) }.firstOrNull()
                        ?: return@schedule
                    if (actual == current.actualName) return@schedule
                    val updated = current.copy(actualName = actual)
                    published = updated
                    MdnsRuntime.log(
                        "Conflict check: now advertising ${displayName(actual)} (requested ${displayName(config.hostname)})"
                    )
                    publishLiveLocked(updated)
                }
            }, 2500, TimeUnit.MILLISECONDS)
        } catch (_: RejectedExecutionException) {
        }
    }

    private fun publishLiveLocked(entry: Published) {
        MdnsRuntime.update(
            MdnsRuntime.Status(
                phase = MdnsRuntime.Phase.ADVERTISING,
                hostname = entry.config.hostname,
                actualName = entry.actualName,
                conflict = entry.actualName != entry.config.hostname,
                interfaceName = entry.interfaceName,
                ipv4 = entry.ipv4?.hostAddress,
                ipv6 = entry.ipv6?.hostAddress,
                services = entry.services,
                message = entry.message,
            )
        )
        val address = entry.ipv4?.hostAddress ?: entry.ipv6?.hostAddress ?: getString(R.string.service_none)
        val primaryService = entry.services.firstOrNull()?.type ?: getString(R.string.service_none)
        updateNotification(
            getString(R.string.notification_title, displayName(entry.actualName)),
            getString(R.string.notification_text, address, primaryService)
        )
    }

    /**
     * JmDNS builds its IPv6 group as an unscoped ff02::fb, which fails to send
     * on Android's link-local IPv6 multicast. Re-point the private _group field
     * at ff02::fb scoped to the interface before JmDNS's first probe fires.
     */
    private fun scopeIpv6Group(instance: JmDNS, address: java.net.InetAddress, iface: NetworkInterface?) {
        if (address !is Inet6Address) return
        val impl = instance as? JmDNSImpl ?: return
        val network = iface ?: NetworkInterface.getByInetAddress(address)
        if (network == null) {
            MdnsRuntime.log("IPv6 scope setup failed: no interface for ${address.hostAddress}")
            return
        }
        try {
            val raw = java.net.InetAddress.getByName("ff02::fb").address
            val scoped = Inet6Address.getByAddress(null, raw, network.index)
            impl.socket?.apply {
                try {
                    // Android otherwise routes IPv6 multicast via dummy0 on some devices.
                    getSystemService(ConnectivityManager::class.java).activeNetwork?.bindSocket(this)
                } catch (_: Exception) {
                }
                networkInterface = network
                try {
                    // Explicitly select the outgoing interface for IPv6 multicast;
                    // otherwise Android may route it through dummy0.
                    val pfd = ParcelFileDescriptor.fromDatagramSocket(this)
                    try {
                        Os.setsockoptInt(
                            pfd.fileDescriptor,
                            OsConstants.IPPROTO_IPV6,
                            OsConstants.IPV6_MULTICAST_IF,
                            network.index
                        )
                    } finally {
                        pfd.close()
                    }
                } catch (e: Exception) {
                    MdnsRuntime.log("IPv6 multicast interface option failed: ${e.message ?: e.javaClass.simpleName}")
                }
                try {
                    joinGroup(java.net.InetSocketAddress(scoped, DNSConstants.MDNS_PORT), network)
                } catch (_: Exception) {
                }
            }
            val field = JmDNSImpl::class.java.getDeclaredField("_group")
            field.isAccessible = true
            field.set(impl, scoped)
            MdnsRuntime.log("IPv6 multicast group scoped to ${network.name} (index ${network.index})")
        } catch (e: Exception) {
            MdnsRuntime.log("IPv6 multicast scope setup failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun buildServices(config: AdvertiseConfig): List<ServiceInfo> {
        val list = mutableListOf<ServiceInfo>()
        if (config.httpEnabled) {
            list += ServiceInfo.create(
                "_http._tcp.local.", config.hostname, config.httpPort, 0, 0, config.txt
            )
        }
        if (config.sshEnabled) {
            list += ServiceInfo.create(
                "_ssh._tcp.local.", config.hostname, config.sshPort, 0, 0, emptyMap<String, String>()
            )
        }
        if (config.sftpEnabled) {
            list += ServiceInfo.create(
                "_sftp-ssh._tcp.local.", config.hostname, config.sshPort, 0, 0, emptyMap<String, String>()
            )
        }
        return list
    }

    private fun reannounceLocked() {
        val entry = published ?: return
        for (instance in entry.instances) {
            try {
                sendAnnouncement(instance)
            } catch (e: Exception) {
                MdnsRuntime.log("Heartbeat re-announce failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** Sends an unsolicited authoritative response with the current host and service records. */
    private fun sendAnnouncement(instance: JmDNS) {
        val impl = instance as? JmDNSImpl ?: return
        val out = DNSOutgoing(DNSConstants.FLAGS_QR_RESPONSE or DNSConstants.FLAGS_AA)
        val ttl = DNSConstants.DNS_TTL
        for (record in impl.localHost.answers(DNSRecordClass.CLASS_ANY, DNSRecordClass.UNIQUE, ttl)) {
            out.addAnswer(record, 0L)
        }
        for (service in impl.services.values) {
            val info = service as? ServiceInfoImpl ?: continue
            for (record in info.answers(DNSRecordClass.CLASS_ANY, DNSRecordClass.UNIQUE, ttl, impl.localHost)) {
                out.addAnswer(record, 0L)
            }
        }
        impl.send(out)
    }

    private fun unpublishLocked() {
        val old = published
        published = null
        old?.instances?.let(::closeInstances)
        releaseMulticastLock()
        releaseWakeLock()
    }

    private fun closeInstances(instances: List<JmDNS>) {
        if (instances.size <= 1) {
            instances.forEach(::closeQuietly)
            return
        }
        // JmDNS.close() can wait several seconds; close IPv4 and IPv6 in parallel.
        val threads = instances.map { instance ->
            Thread({ closeQuietly(instance) }, "mdns-close").apply { start() }
        }
        threads.forEach { thread ->
            try {
                thread.join(6500)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    private fun closeQuietly(instance: JmDNS) {
        try {
            instance.unregisterAllServices()
        } catch (_: Exception) {
        }
        try {
            instance.close()
        } catch (_: Exception) {
        }
    }

    private fun stopAdvertising() {
        val hostname = requested?.hostname ?: HostnameStore.get(this)
        requested = null
        HeartbeatReceiver.cancel(this)
        unregisterNetworkCallback()
        MdnsRuntime.update(MdnsRuntime.Status(MdnsRuntime.Phase.STOPPED, hostname))
        MdnsRuntime.log("Advertising stopped")
        execute { synchronized(lock) { unpublishLocked() } }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun refresh(force: Boolean) {
        if (requested == null) return
        execute { sync(force) }
    }

    private fun execute(task: () -> Unit) {
        try {
            worker.execute(task)
        } catch (_: RejectedExecutionException) {
        }
    }

    private fun acquireMulticastLock() {
        if (multicastLock?.isHeld == true) return
        try {
            val wifi = applicationContext.getSystemService(WifiManager::class.java)
            multicastLock = wifi.createMulticastLock("LanName-mDNS").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (e: Exception) {
            MdnsRuntime.log("Multicast lock unavailable: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun releaseMulticastLock() {
        val lock = multicastLock ?: return
        multicastLock = null
        try {
            if (lock.isHeld) lock.release()
        } catch (_: Exception) {
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock(keepAwake: Boolean) {
        MdnsRuntime.log("Wake lock acquire request: keepAwake=$keepAwake, held=${wakeLock?.isHeld}")
        if (!keepAwake) {
            releaseWakeLock()
            return
        }
        if (wakeLock?.isHeld == true) return
        try {
            val power = getSystemService(PowerManager::class.java)
            wakeLock = power.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "LanName:mDNS"
            ).apply {
                setReferenceCounted(false)
                acquire()
            }
            MdnsRuntime.log("Partial wake lock acquired")
        } catch (e: Exception) {
            MdnsRuntime.log("Wake lock unavailable: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        MdnsRuntime.log("Releasing partial wake lock")
        wakeLock = null
        try {
            if (lock.isHeld) lock.release()
        } catch (_: Exception) {
        }
    }

    private fun registerNetworkCallback() {
        if (callbackRegistered) return
        try {
            getSystemService(ConnectivityManager::class.java)
                .registerDefaultNetworkCallback(networkCallback)
            callbackRegistered = true
        } catch (e: Exception) {
            MdnsRuntime.log("Could not watch network changes: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun unregisterNetworkCallback() {
        if (!callbackRegistered) return
        callbackRegistered = false
        try {
            getSystemService(ConnectivityManager::class.java)
                .unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
    }

    private fun defaultNetworkAddresses(): NetworkAddresses {
        val cm = getSystemService(ConnectivityManager::class.java)
        val network = cm.activeNetwork ?: return NetworkAddresses(null, null, null, false)
        val capabilities = cm.getNetworkCapabilities(network)
        val isLan = capabilities != null &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
        val interfaceName = cm.getLinkProperties(network)?.interfaceName
        val iface = interfaceName?.let { NetworkInterface.getByName(it) }
            ?: return NetworkAddresses(interfaceName, null, null, isLan)
        val all = iface.inetAddresses.toList()
        val v4 = all.filterIsInstance<Inet4Address>().filter { !it.isLoopbackAddress }
        val v6 = all.filterIsInstance<Inet6Address>()
            .filter { !it.isLoopbackAddress && !it.isMulticastAddress }
        val ipv4 = v4.firstOrNull { it.isSiteLocalAddress } ?: v4.firstOrNull()
        val ipv6 = v6.firstOrNull { !it.isLinkLocalAddress } ?: v6.firstOrNull { it.isLinkLocalAddress }
        return NetworkAddresses(interfaceName, ipv4, ipv6, isLan)
    }

    private fun labelFromJmdnsName(raw: String?): String? {
        val label = raw?.trim()?.trimEnd('.')?.removeSuffix(".local")?.trimEnd('.') ?: return null
        if (label.isEmpty()) return null
        return label.lowercase()
    }

    private fun displayName(hostname: String): String = "$hostname.local"

    private fun notification(title: String, text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val copy = PendingIntent.getActivity(
            this, 2, Intent(this, CopyHostnameActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val settings = PendingIntent.getActivity(
            this, 3, Intent(this, SettingsActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, MdnsService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_copy),
                    getString(R.string.copy),
                    copy
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_settings),
                    getString(R.string.action_settings),
                    settings
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_stop),
                    getString(R.string.stop),
                    stop
                ).build()
            )
        return builder.build()
    }

    private fun foreground(notification: Notification): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceCompat.startForeground(
                    this, NOTIFICATION_ID, notification, ForegroundServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, 0)
            }
            true
        } catch (e: Exception) {
            MdnsRuntime.log("Could not start foreground service: ${e.message ?: e.javaClass.simpleName}")
            false
        }
    }

    private fun updateNotification(title: String, text: String) {
        if (requested == null) return
        foreground(notification(title, text))
    }

    override fun onDestroy() {
        if (serviceInstance === this) serviceInstance = null
        HeartbeatReceiver.cancel(this)
        unregisterNetworkCallback()
        val hostname = requested?.hostname ?: HostnameStore.get(this)
        requested = null
        execute { synchronized(lock) { unpublishLocked() } }
        worker.shutdown()
        scheduler.shutdownNow()
        if (MdnsRuntime.status.phase != MdnsRuntime.Phase.STOPPED) {
            MdnsRuntime.update(MdnsRuntime.Status(MdnsRuntime.Phase.STOPPED, hostname))
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "mdns"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "com.lanname.app.action.STOP"

        @Volatile
        private var serviceInstance: MdnsService? = null

        fun heartbeat(context: Context): Boolean {
            val service = serviceInstance ?: return false
            service.execute { synchronized(service.lock) { service.reannounceLocked() } }
            return true
        }

        fun start(context: Context): Boolean {
            return try {
                context.startForegroundService(Intent(context, MdnsService::class.java))
                true
            } catch (e: RuntimeException) {
                val reason = "Could not start advertising: ${e.message ?: e.javaClass.simpleName}"
                MdnsRuntime.log(reason)
                MdnsRuntime.update(
                    MdnsRuntime.Status(
                        phase = MdnsRuntime.Phase.ERROR,
                        hostname = HostnameStore.get(context),
                        message = reason,
                    )
                )
                false
            }
        }

        fun stop(context: Context): Boolean {
            return try {
                context.startService(
                    Intent(context, MdnsService::class.java).setAction(ACTION_STOP)
                )
                true
            } catch (e: RuntimeException) {
                MdnsRuntime.log("Could not stop advertising: ${e.message ?: e.javaClass.simpleName}")
                false
            }
        }
    }
}
