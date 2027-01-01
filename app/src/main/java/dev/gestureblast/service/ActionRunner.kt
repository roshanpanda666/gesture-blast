package dev.gestureblast.service

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import dev.gestureblast.core.Action
import dev.gestureblast.core.SoundMode
import dev.gestureblast.core.nextSoundMode

/** Carries out the actions. Anything that fails is told to the user in a toast. */
class ActionRunner(private val service: AccessibilityService, private val torch: Torch, private val main: Handler) {
    private val audio = service.getSystemService(AudioManager::class.java)
    private val notifications = service.getSystemService(NotificationManager::class.java)

    private val rose = RoseLink(service, ::tell)

    /** Whether it was started, as far as one can tell at once. */
    fun run(action: Action): Boolean {
        val problem = when (action) {
            is Action.OpenApp -> openApp(action)
            Action.CycleSound -> setSound(nextSoundMode(soundMode(), notifications.isNotificationPolicyAccessGranted))
            is Action.SetSound -> setSound(action.mode)
            Action.Flashlight -> torch.toggle()
            Action.PlayPause -> mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            Action.NextTrack -> mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            Action.Screenshot -> global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, "take a screenshot")
            Action.LockScreen -> global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, "lock the screen")
            Action.BatterySaverSettings -> start(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), "battery saver settings")
            is Action.Rose -> rose.run(action)
        }
        problem?.let(::tell)
        return problem == null
    }

    private fun openApp(a: Action.OpenApp): String? {
        val intent = service.packageManager.getLaunchIntentForPackage(a.packageName)
            ?: return "${a.appName} is no longer installed"
        return start(intent, a.appName)
    }

    private fun start(intent: Intent, name: String): String? =
        runCatching { service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .fold({ null }, { "Could not open $name" })

    private fun global(action: Int, what: String): String? =
        if (service.performGlobalAction(action)) null else "Android did not $what"

    /** Goes to the app that played last, like a key on a headset. */
    private fun mediaKey(code: Int): String? {
        val t = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
        return null
    }

    private fun soundMode() = when (audio.ringerMode) {
        AudioManager.RINGER_MODE_SILENT -> SoundMode.SILENT
        AudioManager.RINGER_MODE_VIBRATE -> SoundMode.VIBRATE
        else -> SoundMode.RING
    }

    private fun setSound(mode: SoundMode): String? {
        val set = runCatching {
            audio.ringerMode = when (mode) {
                SoundMode.RING -> AudioManager.RINGER_MODE_NORMAL
                SoundMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
                SoundMode.SILENT -> AudioManager.RINGER_MODE_SILENT
            }
        }
        if (set.isFailure) return "Allow Do Not Disturb access in Gesture Blast to enter or leave silent"
        // Android 17 can ignore sound changes from apps in the background without an error.
        main.postDelayed({
            tell(if (soundMode() == mode) "Sound: ${mode.label}" else "Android did not change the sound mode")
        }, SOUND_CHECK_MS)
        return null
    }

    private fun tell(text: String) = Toast.makeText(service, text, Toast.LENGTH_SHORT).show()

    private companion object {
        const val SOUND_CHECK_MS = 200L
    }
}
