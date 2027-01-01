package dev.gestureblast.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.gestureblast.PresetStore
import dev.gestureblast.core.BlastEngine
import dev.gestureblast.core.BlastEngine.Effect
import dev.gestureblast.core.BlastEngine.Ending
import dev.gestureblast.core.ChordDetector.Signal
import dev.gestureblast.service.VolumeEvent

/** The real detector and the real presets, but nothing runs. */
class PracticeActivity : KeyPageActivity("Practice") {
    private val main = Handler(Looper.getMainLooper())
    private val store by lazy { PresetStore(this) }
    private val engine = BlastEngine { store.presets }
    private val tick = Runnable { perform(engine.tick(SystemClock.uptimeMillis())) }
    private lateinit var widget: WidgetView
    private lateinit var hint: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refresh()
    }

    override fun build(page: LinearLayout) {
        page.stack(text(this, "Nothing you do here runs an action or changes the volume.", color = Palette.GREY), 20)
        if (!ServiceStatus(this).isOn) {
            page.stack(text(this, "The service is off. Practice still works, but if the accessibility shortcut is set up, " +
                "Android may hide presses of both keys.", 14f, Palette.RED))
        }
        widget = WidgetView(this).apply { visibility = View.INVISIBLE }
        val stage = FrameLayout(this)
        stage.addView(widget, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        page.stack(stage, 24)
        hint = text(this, START, 17f).apply {
            gravity = Gravity.CENTER
            minLines = 2
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        page.stack(hint, 16)

        page.stack(DotTextView(this, "Your patterns", 2f).apply { isAccessibilityHeading = true }, 24)
        val active = store.presets.filter { it.enabled }
        if (active.isEmpty()) page.stack(text(this, "No preset is enabled.", color = Palette.GREY))
        for (p in active) {
            page.addView(row(this).apply {
                beside(text(context, p.action.label, 15f, Palette.GREY), 1f)
                beside(PatternView(context, 1.6f).apply { pattern = p.pattern }, startDp = 12)
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
        }
    }

    override fun onPause() {
        perform(engine.dismiss(SystemClock.uptimeMillis()))
        super.onPause()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onVolume(e: VolumeEvent) = perform(engine.onKey(e.key, e.pressed, e.tMs, e.cancelled).effects)

    private fun perform(effects: List<Effect>) {
        effects.forEach(::perform)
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
            Effect.Hide -> widget.visibility = View.INVISIBLE
        }
    }

    private companion object {
        const val START = "Press both volume keys together, twice."
    }
}
