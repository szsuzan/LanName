package com.lanname.app

import android.app.Application

class LanNameApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // JmDNS reads this once at class load. A 30-minute TTL keeps records
        // cached across Android sleep/Doze gaps; HeartbeatReceiver wakes
        // periodically to re-announce them.
        System.setProperty("net.dns.ttl", "1800")
        HostnameStore.ensureInitialized(this)
    }
}
