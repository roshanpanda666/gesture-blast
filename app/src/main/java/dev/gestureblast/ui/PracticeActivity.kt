package dev.gestureblast.ui

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.gestureblast.PresetStore
import dev.gestureblast.core.BlastEngine
import dev.gestureblast.core.BlastEngine.Effect
import dev.gestureblast.core.BlastEngine.Ending
import dev.gestureblast.core.ChordDetector.Signal
import dev.gestureblast.core.MotionMatcher
import dev.gestureblast.core.MotionSample
import dev.gestureblast.core.Preset
import dev.gestureblast.core.Sensitivity
import dev.gestureblast.core.TapMatcher
import dev.gestureblast.core.TapPattern
import dev.gestureblast.core.Vec
import dev.gestureblast.service.MotionLog
import dev.gestureblast.service.MotionSource
import dev.gestureblast.service.TapLog
import dev.gestureblast.service.TapSource
import dev.gestureblast.service.VolumeEvent
import kotlin.math.roundToInt

/** The real detector and the real presets, but nothing runs. */
class PracticeActivity : KeyPageActivity("Practice") {
    private val main = Handler(Looper.getMainLooper())
    private val store by lazy { PresetStore(this) }
    private val engine = BlastEngine { store.presets }
    private val tick = Runnable { perform(engine.tick(SystemClock.uptimeMillis())) }
    private val motion by lazy { MotionSource(this, ::onMotion) }
    private var active: List<Preset> = emptyList()
    private var matcher = MotionMatcher()
    private val knocks by lazy { TapSource(this, ::onKnock) }
    private var tapMatcher = TapMatcher()
    private lateinit var widget: WidgetView
    private lateinit var hint: TextView

    override fun onResume() {
        super.onResume()
        refresh()
        motion.start()
        knocks.start()
    }

    override fun build(page: LinearLayout) {
        val status = ServiceStatus(this)
        shortcutCard(status)?.let { page.stack(it, 16) }
        if (!status.isOn) {
            page.stack(text(this, "The service is off. Practice still works, but the widget will not open in other apps.", 14f, Palette.RED), 16)
        }
        widget = WidgetView(this).apply { visibility = View.INVISIBLE }
        hint = text(this, START, 17f).apply {
            gravity = Gravity.CENTER
            minLines = 2
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        page.stack(column(this).apply {
            background = box(context, Palette.CARD, 28)
            clipToOutline = true
            addView(FrameLayout(context).apply {
                addView(DotField(context, 190))
                addView(widget, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
            })
            addView(hint.apply { setPadding(dp(20), dp(6), dp(20), dp(4)) })
            addView(text(context, "Nothing you do here runs an action or changes the volume.", 13f, Palette.GREY).apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), 0, dp(20), dp(20))
            })
        }, 16)

        active = store.presets.filter { it.enabled }
        page.section("Your gestures")
        if (active.isEmpty()) page.stack(text(this, "No gesture is switched on.", color = Palette.GREY))
        else page.stack(presetList(this, active) { null })

        page.section("Tuning")
        val now = store.sensitivity
        matcher = MotionMatcher(store.classifier())
        tapMatcher = TapMatcher(now.scale)
        page.stack(card(this).apply {
            addView(text(context, "Sensitivity of motions and taps", 16f))
            stack(text(context, "High needs less effort, but may react when you did not mean it.", 14f, Palette.GREY), 4)
            stack(segments(context, Sensitivity.entries.map { it.label }, now.ordinal) {
                store.sensitivity = Sensitivity.entries[it]
                refresh()
            }, 14)
        })
        val taught = store.profile != null
        page.stack(card(this).apply {
            addView(text(context, "Your shake, chop and twist", 16f))
            stack(text(context, if (taught) "The app goes by the motions you taught it." else
                "If the app mixes them up, teach it yours. You make each one three times.", 14f, Palette.GREY), 4)
            stack(row(context).apply {
                beside(button(context, if (taught) "Teach again" else "Teach my motions") {
                    startActivity(Intent(context, TeachActivity::class.java))
                }, 1f)
                if (taught) beside(button(context, "Forget") {
                    store.profile = null
                    refresh()
                }, 1f, 8)
            }, 14)
        })
        page.stack(card(this).apply {
            addView(row(context).apply {
                beside(text(context, "Pocket guard", 16f), 1f)
                beside(toggle(context, store.pocketGuard, "Pocket guard") { store.pocketGuard = it }, startDp = 12)
            })
            stack(text(context, "Ignores motions and taps while something covers the sensor beside the earpiece. " +
                "It does not apply on this screen.", 14f, Palette.GREY), 2)
        })
        if (!motion.supported) page.stack(text(this, "This phone has no gyroscope, so motions do not work.", 14f, Palette.RED))
    }

    private fun onMotion(s: MotionSample) {
        val seen = matcher.onSample(s, active)
        val t = SystemClock.uptimeMillis()
        if (matcher.moving) engine.onMoving(t)
        if (matcher.likely) perform(engine.onGesture(t))
        if (matcher.moving) widget.motion(s)
        if (seen == null) return
        MotionLog.add("practice", seen)
        val perSecond = (1000 / seen.features.cycleMs).roundToInt().coerceAtLeast(1)
        val name = seen.builtIn?.let { "${it.label} ($perSecond a second)" } ?: "Your movement"
        val preset = seen.preset
        if (preset != null) {
            show(name, preset, t)
        } else {
            hint.text = if (seen.builtIn != null) "$name: seen. No preset uses it." else "A movement ($perSecond a second), but not one I know."
        }
    }

    /** A finger on the screen shakes the phone like one on its back. */
    override fun onTouch() {
        tapMatcher.cancel()
        if (widget.asking) perform(engine.dismiss(SystemClock.uptimeMillis()))
    }

    private fun onKnock(tMs: Long, acc: Vec) {
        val t = SystemClock.uptimeMillis()
        when (val e = tapMatcher.onSample(tMs, acc, active)) {
            null -> {}
            is TapMatcher.Event.Tap -> {
                TapLog.note("tap ${e.soFar}")
                if (e.soFar.count > 1) perform(engine.onGesture(t))
                widget.taps(e.soFar)
            }
            TapMatcher.Event.Dropped -> {
                TapLog.note("dropped")
                widget.taps(null)
            }
            is TapMatcher.Event.End -> {
                TapLog.note("end ${e.pattern} ${e.preset?.action?.label}")
                val preset = e.preset
                if (preset != null) show("Taps", preset, t)
                else if (e.pattern.count >= TapPattern.MIN_TAPS) hint.text = "${e.pattern.spoken}. No preset has this rhythm."
            }
        }
    }

    /** [name] was recognised, and is the gesture of [preset]. */
    private fun show(name: String, preset: Preset, t: Long) {
        val effects = engine.onMotion(preset, t)
        perform(effects)
        hint.text = if (effects.any { it is Effect.Tell || it is Effect.End || it is Effect.Ask }) "$name: this would run ${preset.action.label}"
            else "$name: seen, but ${preset.action.label} works only while the widget is open."
    }

    override fun onPause() {
        motion.stop()
        knocks.stop()
        perform(engine.dismiss(SystemClock.uptimeMillis()))
        super.onPause()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onVolume(e: VolumeEvent) {
        // Pressing a key knocks on the phone too.
        tapMatcher.cancel()
        perform(engine.onKey(e.key, e.pressed, e.tMs, e.cancelled).effects)
    }

    private fun perform(effects: List<Effect>) {
        effects.forEach(::perform)
        // These vibrate, which is no tapping.
        if (effects.any { it is Effect.Open || it is Effect.End || it is Effect.Tell || it is Effect.Ask }) tapMatcher.cancel(VIBRATION_MS)
        main.removeCallbacks(tick)
        engine.deadlineMs?.let { main.postAtTime(tick, it) }
    }

    private fun perform(effect: Effect) {
        when (effect) {
            Effect.RememberVolume -> {}
            is Effect.Chord -> when (effect.signal) {
                Signal.CHORD -> hint.text = "Once. Now both keys again, quickly."
                Signal.HELD_TOO_LONG -> hint.text = "Held too long. Press both keys and let go."
                Signal.NOT_TOGETHER -> hint.text = "Not together. Press both keys at the same moment."
                Signal.DOUBLE_CHORD, Signal.NONE -> {}
            }
            is Effect.Open -> {
                hint.text = "Open. Enter a pattern."
                widget.visibility = View.VISIBLE
                widget.open(effect.slots, effect.timeoutMs)
            }
            Effect.Watch -> {
                widget.visibility = View.VISIBLE
                widget.watch()
            }
            is Effect.Ask -> {
                widget.visibility = View.VISIBLE
                widget.ask(effect.preset, effect.ms)
                hint.text = "This would run ${effect.preset.action.label} in ${effect.ms / 1000} seconds. Touching the screen stops it."
            }
            is Effect.Tell -> {
                widget.visibility = View.VISIBLE
                widget.end(Ending.MATCHED, effect.preset)
                hint.text = "This would run: ${effect.preset.action.label}"
            }
            is Effect.Step -> widget.step(effect.entered)
            is Effect.End -> {
                widget.end(effect.ending, effect.preset)
                hint.text = when (effect.ending) {
                    Ending.MATCHED -> "This would run: ${effect.preset?.action?.label}"
                    Ending.NO_MATCH -> "No preset has this pattern. Start again with both keys, twice."
                    Ending.TIMED_OUT -> "Time ran out. Start again with both keys, twice."
                    Ending.HELD_BOTH -> "Closed, to make way for Android's shortcut."
                    Ending.DISMISSED -> START
                }
            }
            is Effect.Stopped -> hint.text = "Stopped. ${effect.preset.action.label} would not run."
            Effect.Hide -> widget.visibility = View.INVISIBLE
        }
    }

    private companion object {
        const val START = "Press both volume keys together, twice. Or make a motion, or tap the back."
        const val VIBRATION_MS = 400L
    }
}
