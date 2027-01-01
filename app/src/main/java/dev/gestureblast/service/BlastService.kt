package dev.gestureblast.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import dev.gestureblast.PresetStore
import dev.gestureblast.core.Action
import dev.gestureblast.core.BlastEngine
import dev.gestureblast.core.BlastEngine.Effect
import dev.gestureblast.core.BlastEngine.Ending
import dev.gestureblast.core.VolumeKey

/** Connects the volume keys, the [BlastEngine], the widget and the actions. Main thread only. */
class BlastService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var engine: BlastEngine
    private lateinit var volume: VolumeMemo
    private lateinit var torch: Torch
    private lateinit var runner: ActionRunner
    private lateinit var window: WidgetWindow
    private var started = false

    private val tick = Runnable { perform(engine.tick(now())) }
    private val restoreVolume = Runnable { volume.restore() }

    /** Keys whose press went to a screen of this app; the release belongs there too. */
    private val tapped = mutableSetOf<VolumeKey>()

    override fun onServiceConnected() {
        stop()
        val store = PresetStore(this)
        engine = BlastEngine { store.presets }
        volume = VolumeMemo(getSystemService(AudioManager::class.java))
        torch = Torch(this, main).also { it.start() }
        runner = ActionRunner(this, torch, main)
        window = WidgetWindow(this) { perform(engine.dismiss(now())) }
        started = true
    }

    /**
     * The system looks for its own key combinations before it asks here, so nothing this returns can
     * take the accessibility shortcut away. It waits for the answer, so slow work is posted.
     */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        val key = event.volumeKey ?: return false
        if (!started) return false
        val e = event.toVolumeEvent() ?: return key in tapped || engine.isConsumed(key)

        val tap = KeyTap.listener
        if (e.pressed) {
            if (tap != null) {
                tapped += key
                tap(e)
                return true
            }
            tapped -= key
        } else if (tapped.remove(key)) {
            tap?.invoke(e)
            return true
        }

        val r = engine.onKey(key, e.pressed, e.tMs, e.cancelled)
        // This cannot wait: once the key event goes on, the volume changes.
        if (Effect.RememberVolume in r.effects) volume.remember()
        main.post { perform(r.effects) }
        return r.consumed
    }

    private fun perform(effects: List<Effect>) {
        if (!started) return
        effects.forEach(::perform)
        main.removeCallbacks(tick)
        engine.deadlineMs?.let { main.postAtTime(tick, it) }
    }

    private fun perform(effect: Effect) {
        when (effect) {
            Effect.RememberVolume, is Effect.Chord -> {}
            is Effect.Open -> {
                window.show()?.open(effect.slots, effect.timeoutMs)
                // Android may act on volume down late, as it waits for a screenshot combination.
                main.removeCallbacks(restoreVolume)
                main.postDelayed(restoreVolume, VOLUME_SETTLE_MS)
            }
            is Effect.Step -> window.view?.step(effect.entered)
            is Effect.End -> {
                window.view?.end(effect.ending, effect.preset)
                if (effect.ending == Ending.MATCHED) effect.preset?.let { run(it.action) }
            }
            Effect.Hide -> window.hide()
        }
    }

    private fun run(action: Action) {
        // The action may change the sound mode, which must not be undone afterwards.
        main.removeCallbacks(restoreVolume)
        volume.restore()
        if (action == Action.Screenshot) {
            window.hide()
            main.postDelayed({ runner.run(action) }, WIDGET_GONE_MS)
        } else {
            runner.run(action)
        }
    }

    private fun stop() {
        if (!started) return
        started = false
        main.removeCallbacksAndMessages(null)
        tapped.clear()
        window.hide()
        torch.stop()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        stop()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    private companion object {
        const val VOLUME_SETTLE_MS = 250L
        /** So that the widget is not in the screenshot. */
        const val WIDGET_GONE_MS = 300L

        /** The clock of key events and of [Handler]. */
        fun now() = SystemClock.uptimeMillis()
    }
}
