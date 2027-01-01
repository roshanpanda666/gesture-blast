package dev.gestureblast.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.gestureblast.PresetStore
import dev.gestureblast.ui.ServiceStatus

/** The Quick Settings tile that switches all gestures off and on. */
class PauseTile : TileService() {
    override fun onStartListening() = show()

    override fun onClick() {
        val store = PresetStore(this)
        store.paused = !store.paused
        show()
    }

    private fun show() {
        val tile = qsTile ?: return
        val on = ServiceStatus(this).isOn
        val paused = PresetStore(this).paused
        tile.state = if (!on) Tile.STATE_UNAVAILABLE else if (paused) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.subtitle = if (!on) "Service is off" else if (paused) "Paused" else "On"
        tile.updateTile()
    }
}
