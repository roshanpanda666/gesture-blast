package dev.gestureblast.service

import android.view.KeyEvent
import dev.gestureblast.core.VolumeKey

data class VolumeEvent(val key: VolumeKey, val pressed: Boolean, val tMs: Long, val cancelled: Boolean)

/** Null for other keys, and for the repeats of a held key. */
fun KeyEvent.toVolumeEvent(): VolumeEvent? {
    val key = volumeKey ?: return null
    if (repeatCount > 0) return null
    return VolumeEvent(key, action == KeyEvent.ACTION_DOWN, eventTime, isCanceled)
}

val KeyEvent.volumeKey: VolumeKey?
    get() = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> VolumeKey.UP
        KeyEvent.KEYCODE_VOLUME_DOWN -> VolumeKey.DOWN
        else -> null
    }

/**
 * Lets the practice and edit screens take the volume keys while they are in front. They need the
 * service for this: when the accessibility shortcut is set up, Android keeps a press of both keys
 * from apps, but not from the service. Main thread only.
 */
object KeyTap {
    var listener: ((VolumeEvent) -> Unit)? = null
}
