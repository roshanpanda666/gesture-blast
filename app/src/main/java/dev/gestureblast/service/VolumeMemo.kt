package dev.gestureblast.service

import android.media.AudioManager

/**
 * The presses that open the widget also reach the system, because nobody can know yet what they
 * will become. This puts the volume back to what it was before them.
 */
class VolumeMemo(private val audio: AudioManager) {
    private var before: Map<Int, Int> = emptyMap()
    private var mode = AudioManager.RINGER_MODE_NORMAL

    /** Fast enough to run while the system waits for the key event. */
    fun remember() {
        mode = audio.ringerMode
        before = STREAMS.associateWith { runCatching { audio.getStreamVolume(it) }.getOrDefault(-1) }
    }

    /** Does nothing the second time. */
    fun restore() {
        if (before.isEmpty()) return
        // A press can take the phone out of vibrate or silent, or into it.
        runCatching { if (audio.ringerMode != mode) audio.ringerMode = mode }
        for ((stream, volume) in before) {
            // In vibrate and silent, setting these would change the mode.
            if (mode != AudioManager.RINGER_MODE_NORMAL && stream in RINGER_STREAMS) continue
            runCatching {
                if (volume >= 0 && audio.getStreamVolume(stream) != volume) audio.setStreamVolume(stream, volume, 0)
            }
        }
        before = emptyMap()
    }

    private companion object {
        val STREAMS = listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_ALARM, AudioManager.STREAM_VOICE_CALL)
        val RINGER_STREAMS = setOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION)
    }
}
