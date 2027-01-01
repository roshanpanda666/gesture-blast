package dev.gestureblast.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import dev.gestureblast.PresetStore
import dev.gestureblast.core.Action
import dev.gestureblast.core.BlastEngine
import dev.gestureblast.core.BlastEngine.Effect
import dev.gestureblast.core.BlastEngine.Ending
import dev.gestureblast.core.MotionMatcher
import dev.gestureblast.core.MotionSample
import dev.gestureblast.core.Preset
import dev.gestureblast.core.TapMatcher
import dev.gestureblast.core.Trigger
import dev.gestureblast.core.Vec
import dev.gestureblast.core.VolumeKey
import java.io.FileDescriptor
import java.io.PrintWriter

/** Connects the volume keys, the [BlastEngine], the widget and the actions. Main thread only. */
class BlastService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var engine: BlastEngine
    private lateinit var volume: VolumeMemo
    private lateinit var torch: Torch
    private lateinit var runner: ActionRunner
    private lateinit var window: WidgetWindow
    private lateinit var store: PresetStore
    private lateinit var motion: MotionSource
    private var matcher = MotionMatcher()
    private var moving: List<Preset> = emptyList()
    private lateinit var knocks: TapSource
    private lateinit var guard: TouchGuard
    private var tapMatcher = TapMatcher()
    private var tapping: List<Preset> = emptyList()
    private var started = false

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = listen()
    }

    private val tick = Runnable { perform(engine.tick(now())) }
    private val restoreVolume = Runnable { volume.restore() }

    /** Keys whose press went to a screen of this app; the release belongs there too. */
    private val tapped = mutableSetOf<VolumeKey>()

    override fun onServiceConnected() {
        stop()
        store = PresetStore(this)
        engine = BlastEngine { store.presets }
        volume = VolumeMemo(getSystemService(AudioManager::class.java))
        torch = Torch(this, main).also { it.start() }
        runner = ActionRunner(this, torch, main)
        window = WidgetWindow(this) { perform(engine.dismiss(now())) }
        motion = MotionSource(this, ::onMotion)
        knocks = TapSource(this, ::onKnock)
        guard = TouchGuard(this) { tapMatcher.cancel() }
        started = true
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
        store.watch(::readMotions)
        readMotions()
    }

    private fun readMotions() {
        val (taps, motions) = store.presets.filter { it.enabled && it.trigger is Trigger.Moving }.partition { it.trigger is Trigger.Taps }
        moving = motions
        tapping = taps
        matcher = MotionMatcher(store.classifier())
        tapMatcher = TapMatcher(store.sensitivity.scale)
        listen()
    }

    /** Each sensor runs only while a preset needs it. */
    private fun listen() {
        if (!started) return
        val on = getSystemService(PowerManager::class.java).isInteractive
        fun needed(presets: List<Preset>) = on && if (engine.capturing) presets.isNotEmpty() else presets.any { it.anyTime }
        if (needed(moving)) {
            motion.start()
        } else {
            motion.stop()
            matcher.reset()
        }
        if (needed(tapping)) {
            knocks.start()
            guard.show()
        } else {
            knocks.stop()
            guard.hide()
            tapMatcher.cancel()
        }
    }

    private val Preset.anyTime get() = (trigger as? Trigger.Moving)?.anyTime == true

    private fun onMotion(s: MotionSample) {
        // A screen of this app has the gestures for itself.
        if (!started || KeyTap.listener != null) return
        val seen = matcher.onSample(s, moving)
        if (matcher.moving) engine.onMoving(now())
        if (matcher.likely && moving.any { it.anyTime }) perform(engine.onGesture(now()))
        if (matcher.moving) window.view?.motion(s)
        if (seen == null) return
        MotionLog.add("use", seen)
        seen.preset?.let { perform(engine.onMotion(it, now())) }
    }

    private fun onKnock(tMs: Long, acc: Vec) {
        if (!started || KeyTap.listener != null) return
        when (val e = tapMatcher.onSample(tMs, acc, tapping)) {
            null -> {}
            is TapMatcher.Event.Tap -> {
                TapLog.note("tap ${e.soFar}")
                engine.onMoving(now())
                // One knock alone is a phone that is put down.
                if (e.soFar.count > 1 && tapping.any { it.anyTime }) perform(engine.onGesture(now()))
                window.view?.taps(e.soFar)
            }
            TapMatcher.Event.Dropped -> {
                TapLog.note("dropped")
                window.view?.taps(null)
            }
            is TapMatcher.Event.End -> {
                TapLog.note("end ${e.pattern} ${e.preset?.action?.label}")
                e.preset?.let { perform(engine.onMotion(it, now())) }
            }
        }
    }

    /**
     * The system waits for the answer, so slow work is posted. If Android's volume key shortcut is
     * set to anything, presses of both keys never get here: see [dev.gestureblast.core.ShortcutTargets].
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

        // Pressing a key knocks on the phone too.
        tapMatcher.cancel()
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
                // Pressing the keys moved the phone; that is not a gesture.
                matcher.reset()
                tapMatcher.cancel(VIBRATION_MS)
                listen()
                // Android may act on volume down late, as it waits for a screenshot combination.
                main.removeCallbacks(restoreVolume)
                main.postDelayed(restoreVolume, VOLUME_SETTLE_MS)
            }
            is Effect.Step -> window.view?.step(effect.entered)
            is Effect.End -> {
                window.view?.end(effect.ending, effect.preset)
                tapMatcher.cancel(VIBRATION_MS)
                if (effect.ending == Ending.MATCHED) effect.preset?.let { run(it.action) }
            }
            is Effect.Ask -> {
                (window.view ?: window.show())?.ask(effect.preset, effect.ms)
                tapMatcher.cancel(VIBRATION_MS)
            }
            is Effect.Tell -> {
                (window.view ?: window.show())?.end(Ending.MATCHED, effect.preset)
                tapMatcher.cancel(VIBRATION_MS)
                run(effect.preset.action)
            }
            Effect.Watch -> window.show()?.watch()
            Effect.Hide -> {
                window.hide()
                listen()
            }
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
        store.watch(null)
        motion.stop()
        knocks.stop()
        guard.hide()
        unregisterReceiver(screen)
        tapped.clear()
        window.hide()
        torch.stop()
    }

    override fun dump(fd: FileDescriptor?, out: PrintWriter, args: Array<out String>?) {
        MotionLog.dump(out)
        TapLog.dump(out)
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
        /** How long the widget's own vibration could look like taps. */
        const val VIBRATION_MS = 400L
        /** So that the widget is not in the screenshot. */
        const val WIDGET_GONE_MS = 300L

        /** The clock of key events and of [Handler]. */
        fun now() = SystemClock.uptimeMillis()
    }
}
