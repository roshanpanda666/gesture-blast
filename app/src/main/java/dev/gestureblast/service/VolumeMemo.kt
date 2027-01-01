package dev.gestureblast.service

import android.media.AudioManager

/**
 * The presses that open the widget also reach the system, because nobody can know yet what they
 * will become. This puts the volume back to what it was before them.
 */
class VolumeMemo(private val audio: AudioManager) {
    private var before: Map<Int, Int> = emptyMap()

    /** Fast enough to run while the system waits for the key event. */
    fun remember() {
        before = STREAMS.associateWith { runCatching { audio.getStreamVolume(it) }.getOrDefault(-1) }
    }

    /** Does nothing the second time. */
    fun restore() {
        for ((stream, volume) in before) {
            // Ring volume zero can be refused without Do Not Disturb access.
            runCatching {
                if (volume >= 0 && audio.getStreamVolume(stream) != volume) audio.setStreamVolume(stream, volume, 0)
            }
        }
        before = emptyMap()
    }

    private companion object {
        val STREAMS = listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_ALARM, AudioManager.STREAM_VOICE_CALL)
    }
}
