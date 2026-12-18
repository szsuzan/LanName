package com.lanname.app

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class MdnsTileService : TileService() {
    private val listener: (MdnsRuntime.Status) -> Unit = { updateTile() }

    override fun onStartListening() {
        super.onStartListening()
        MdnsRuntime.addListener(listener)
        updateTile()
    }

    override fun onStopListening() {
        MdnsRuntime.removeListener(listener)
        super.onStopListening()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val shouldStop = HostnameStore.isEnabled(this) &&
            MdnsRuntime.status.phase != MdnsRuntime.Phase.STOPPED
        if (shouldStop) {
            HostnameStore.setEnabled(this, false)
            MdnsService.stop(this)
        } else {
            HostnameStore.setEnabled(this, true)
            try {
                MdnsService.start(this)
            } catch (e: Exception) {
                MdnsRuntime.log("Quick Settings start failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val enabled = HostnameStore.isEnabled(this)
        val phase = MdnsRuntime.status.phase
        tile.state = if (enabled && phase != MdnsRuntime.Phase.STOPPED) {
            Tile.STATE_ACTIVE
        } else {
            Tile.STATE_INACTIVE
        }
        tile.label = getString(R.string.app_name)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_notification)
        if (Build.VERSION.SDK_INT >= 29) {
            val name = MdnsRuntime.status.actualName.ifEmpty { HostnameStore.get(this) }
            tile.subtitle = getString(R.string.hostname_display, name)
        }
        tile.updateTile()
    }
}
