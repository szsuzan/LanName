package com.lanname.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager

/**
 * Wakes periodically to re-announce mDNS records. Some devices drop app wake
 * locks after screen-off; refreshing a 30-minute TTL keeps LAN caches valid
 * without holding the CPU awake continuously. Android may throttle these
 * alarms to roughly once every 9 minutes while idle.
 */
class HeartbeatReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_HEARTBEAT) return
        if (!HostnameStore.isEnabled(context)) {
            cancel(context)
            return
        }

        try {
            activeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        activeLock = try {
            context.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LanName:heartbeat")
                .apply {
                    setReferenceCounted(false)
                    acquire(HEARTBEAT_LOCK_TIMEOUT_MS)
                }
        } catch (_: Exception) {
            null
        }

        val appContext = context.applicationContext
        schedule(appContext)
        // The radio may still be waking up; send now and retry during the lock window.
        sendHeartbeat(appContext)
        handler.postDelayed({ sendHeartbeat(appContext) }, 1500)
        handler.postDelayed({ sendHeartbeat(appContext) }, 4000)
    }

    private fun sendHeartbeat(context: Context) {
        if (!HostnameStore.isEnabled(context)) return
        if (!MdnsService.heartbeat(context)) {
            try {
                MdnsService.start(context)
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val ACTION_HEARTBEAT = "com.lanname.app.action.HEARTBEAT"
        private const val REQUEST_CODE = 4
        private const val HEARTBEAT_INTERVAL_MS = 5 * 60 * 1000L
        private const val HEARTBEAT_LOCK_TIMEOUT_MS = 12 * 1000L

        private val handler = Handler(Looper.getMainLooper())

        @Volatile
        private var activeLock: PowerManager.WakeLock? = null

        fun schedule(context: Context) {
            try {
                val alarms = context.getSystemService(AlarmManager::class.java)
                val triggerAt = System.currentTimeMillis() + HEARTBEAT_INTERVAL_MS
                if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
                    alarms.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent(context)
                    )
                } else {
                    // Exact-alarm access not granted: Android still lets this
                    // fire while idle, but may delay it (up to ~9 min in Doze).
                    alarms.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent(context)
                    )
                }
            } catch (e: Exception) {
                MdnsRuntime.log("Heartbeat schedule failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }

        fun cancel(context: Context) {
            try {
                context.getSystemService(AlarmManager::class.java).cancel(pendingIntent(context))
            } catch (_: Exception) {
            }
        }

        private fun pendingIntent(context: Context): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                Intent(context, HeartbeatReceiver::class.java).setAction(ACTION_HEARTBEAT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }
}
