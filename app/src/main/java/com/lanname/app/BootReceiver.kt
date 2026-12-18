package com.lanname.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return
        if (!HostnameStore.isEnabled(context) || !HostnameStore.isBootEnabled(context)) return
        try {
            MdnsService.start(context)
        } catch (e: Exception) {
            Log.w("BootReceiver", "Could not start mDNS service", e)
        }
    }
}
