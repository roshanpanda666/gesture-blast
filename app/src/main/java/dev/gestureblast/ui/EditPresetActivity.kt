package dev.gestureblast.ui

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.gestureblast.PresetStore
import dev.gestureblast.core.Action
import dev.gestureblast.core.BuiltInMotion
import dev.gestureblast.core.DotIcons
import dev.gestureblast.core.MotionRecorder
import dev.gestureblast.core.MotionSample
import dev.gestureblast.core.MotionTemplate
import dev.gestureblast.core.Pattern
import dev.gestureblast.core.Preset
import dev.gestureblast.core.PresetCodec
import dev.gestureblast.core.PresetRules
import dev.gestureblast.core.PresetRules.Problem
import dev.gestureblast.core.SoundMode
import dev.gestureblast.core.TapPattern
import dev.gestureblast.core.TapRecorder
import dev.gestureblast.core.Trigger
import dev.gestureblast.core.VolumeKey
import dev.gestureblast.core.Vec
import dev.gestureblast.service.MotionSource
import dev.gestureblast.service.RoseLink
import dev.gestureblast.service.TapSource
import dev.gestureblast.service.VolumeEvent
import java.util.UUID
import kotlin.concurrent.thread

/** Adds a preset, or edits the one with [EXTRA_ID]. */
class EditPresetActivity : KeyPageActivity("Gesture") {
    private enum class Kind { VOLUME, BUILT_IN, OWN, TAPS }

    private val store by lazy { PresetStore(this) }
    private var existing: Preset? = null
    private var action: Action? = null

    private var kind = Kind.VOLUME
    private var pattern = Pattern.EMPTY
    private var builtIn = BuiltInMotion.SHAKE
    private var template: MotionTemplate? = null
    private var taps: TapPattern? = null
    private var anyTime = true
    private var whenLocked = true

    private val motion by lazy { MotionSource(this, ::onMotion) }
    private var recorder: MotionRecorder? = null
    private val tapSource by lazy { TapSource(this, ::onTapSample) }
    private var tapRecorder: TapRecorder? = null
    private var tapsView: TapsView? = null

    private var patternView: PatternView? = null
    private lateinit var message: TextView
    private lateinit var saveButton: TextView

    /** Null while there is nothing to save yet. */
    private val trigger: Trigger?
        get() = when (kind) {
            Kind.VOLUME -> Trigger.Volume(pattern)
            Kind.BUILT_IN -> Trigger.Motion(builtIn, anyTime)
            Kind.OWN -> template?.let { Trigger.Recorded(it, anyTime) }
            Kind.TAPS -> taps?.let { Trigger.Taps(it, anyTime) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        existing = intent.getStringExtra(EXTRA_ID)?.let { id -> store.presets.find { it.id == id } }
        existing?.let { load(it.trigger); action = it.action; whenLocked = it.whenLocked }
        savedInstanceState?.let { state ->
            state.getString("trigger")?.let(PresetCodec::decode)?.firstOrNull()?.let { load(it.trigger) }
            state.getString("action")?.let(PresetCodec::decode)?.firstOrNull()?.let { action = it.action }
            state.getString("pattern")?.let(Pattern::parse)?.let { pattern = it }
            taps = state.getString("taps")?.let(TapPattern::parse)
            kind = Kind.entries[state.getInt("kind")]
            anyTime = state.getBoolean("anyTime")
            whenLocked = state.getBoolean("whenLocked")
        }
        refresh()
    }

    private fun load(t: Trigger) = when (t) {
        is Trigger.Volume -> {
            kind = Kind.VOLUME
            pattern = t.pattern
        }
        is Trigger.Motion -> {
            kind = Kind.BUILT_IN
            builtIn = t.motion
            anyTime = t.anyTime
        }
        is Trigger.Recorded -> {
            kind = Kind.OWN
            template = t.template
            anyTime = t.anyTime
        }
        is Trigger.Taps -> {
            kind = Kind.TAPS
            taps = t.pattern
            anyTime = t.anyTime
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        // The codec stores whole presets; the other half of each is only a placeholder.
        val filler = Trigger.Motion(BuiltInMotion.SHAKE, true)
        val motion = template?.let { Trigger.Recorded(it, anyTime) } ?: Trigger.Motion(builtIn, anyTime)
        out.putString("trigger", PresetCodec.encode(listOf(Preset("state", motion, Action.Flashlight))))
        action?.let { out.putString("action", PresetCodec.encode(listOf(Preset("state", filler, it)))) }
        out.putString("pattern", pattern.toString())
        out.putString("taps", taps?.toString())
        out.putInt("kind", kind.ordinal)
        out.putBoolean("anyTime", anyTime)
        out.putBoolean("whenLocked", whenLocked)
    }

    override fun onPause() {
        if (recorder != null || tapRecorder != null) {
            stopRecording()
            refresh()
        }
        super.onPause()
    }

    override fun onVolume(e: VolumeEvent) {
        if (e.pressed && kind == Kind.VOLUME) add(e.key)
    }

    private fun add(key: VolumeKey) {
        if (pattern.size >= PresetRules.MAX_STEPS) return
        change(pattern + key)
    }

    private fun change(p: Pattern) {
        pattern = p
        update()
    }

    override fun buildTop(top: LinearLayout) {
        existing?.let { p -> top.beside(iconButton(this, DotIcons.delete, "Delete") { confirmDelete(p) }, startDp = 8) }
    }

    override fun build(page: LinearLayout) {
        patternView = null
        tapsView = null
        message = text(this, "", 14f).apply {
            gravity = Gravity.CENTER
            accessibilityLiveRegion = TextView.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        page.section("When", 20)
        page.grid(
            listOf(tile(this, DotIcons.volume, "Volume keys", kind == Kind.VOLUME) { use(Kind.VOLUME) }) +
                BuiltInMotion.entries.map { m ->
                    tile(this, DotIcons.of(m), m.label, kind == Kind.BUILT_IN && builtIn == m) {
                        builtIn = m
                        use(Kind.BUILT_IN)
                    }
                } +
                tile(this, DotIcons.taps, "Back taps", kind == Kind.TAPS) { use(Kind.TAPS) } +
                tile(this, DotIcons.move, "My movement", kind == Kind.OWN) { use(Kind.OWN) },
        )
        page.stack(card(this).apply {
            when (kind) {
                Kind.VOLUME -> buildPattern(this)
                Kind.BUILT_IN -> addView(text(context, builtIn.how, 14f, Palette.GREY))
                Kind.OWN -> buildRecording(this)
                Kind.TAPS -> buildTaps(this)
            }
            if (kind != Kind.VOLUME) buildAnyTime(this)
        })
        buildActions(page)
    }

    override fun buildBar(bar: LinearLayout) {
        bar.stack(message, 8)
        saveButton = button(this, "Save", strong = true, ::save)
        bar.stack(saveButton, 8)
        update()
    }

    private fun use(k: Kind) {
        stopRecording()
        // A recorded movement is easier to make by accident than the built-in ones.
        if (k != kind) anyTime = k == Kind.BUILT_IN
        kind = k
        refresh()
    }

    private fun buildPattern(card: LinearLayout) {
        card.addView(text(this, "Press the volume keys or the buttons, ${PresetRules.MIN_STEPS} to ${PresetRules.MAX_STEPS} steps.", 14f, Palette.GREY))
        val view = PatternView(this, 3.6f, slots = PresetRules.MAX_STEPS)
        patternView = view
        card.stack(view, 18)
        card.stack(row(this).apply {
            beside(button(context, "▲ Up") { add(VolumeKey.UP) }, 1f)
            beside(button(context, "▼ Down") { add(VolumeKey.DOWN) }, 1f, 8)
            beside(button(context, "Undo") { change(pattern.dropLast()) }, 1f, 8)
        }, 18)
    }

    private fun buildRecording(card: LinearLayout) {
        card.addView(text(this, "Hold the phone still, make one clear movement, and hold it still again. Three times, the same way. " +
            "Later, hold the phone as you do now.", 14f, Palette.GREY))
        if (recorder != null) card.stack(DotField(this, 90), 14)
        card.stack(recordButton(recorder != null, template != null, ::startRecording), 16)
    }

    private fun buildTaps(card: LinearLayout) {
        card.addView(text(this, "Tap the back with a finger: ${TapPattern.MIN_TAPS} to ${TapPattern.MAX_TAPS} taps, with a " +
            "clear pause between groups. Wait a second, then tap the same again.", 14f, Palette.GREY))
        card.stack(FrameLayout(this).apply {
            background = box(context, Color.BLACK, 18)
            minimumHeight = dp(72)
            val p = dp(16)
            setPadding(p, p, p, p)
            tapsView = TapsView(context, 3f, live = tapRecorder != null).also {
                it.pattern = taps.takeIf { tapRecorder == null }
                addView(it, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
            }
        }, 16)
        card.stack(recordButton(tapRecorder != null, taps != null, ::startTapping), 12)
    }

    private fun recordButton(running: Boolean, done: Boolean, start: () -> Unit) =
        button(this, if (running) "■ Stop" else if (done) "● Record again" else "● Record", strong = !done && !running) {
            if (running) stopRecording() else start()
            refresh()
        }.apply { if (running) setTextColor(Palette.RED) }

    private fun buildAnyTime(card: LinearLayout) {
        card.stack(View(this).apply { setBackgroundColor(Palette.DIM); minimumHeight = dp(1) }, 16)
        card.stack(choice("Works any time", "While the screen is on, without the volume keys. Uses some battery.", anyTime) { anyTime = it }, 12)
    }

    private fun choice(name: String, about: String, on: Boolean, onChange: (Boolean) -> Unit) = row(this).apply {
        beside(column(context).apply {
            addView(text(context, name, 15f))
            stack(text(context, about, 13f, Palette.GREY), 2)
        }, 1f)
        beside(toggle(context, on, name, onChange), startDp = 12)
    }

    private fun startRecording() {
        if (!motion.supported) return
        recorder = MotionRecorder(store.classifier())
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        motion.start()
    }

    private fun startTapping() {
        if (!tapSource.supported) return
        tapRecorder = TapRecorder(store.sensitivity.scale)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        tapSource.start()
    }

    /** A finger on the screen shakes the phone like one on its back. */
    override fun onTouch() {
        tapRecorder?.cancel()
    }

    private fun onTapSample(tMs: Long, acc: Vec) {
        val event = tapRecorder?.onSample(tMs, acc) ?: return
        when (event) {
            is TapRecorder.Event.Tap -> tapsView?.pattern = event.soFar
            TapRecorder.Event.Dropped -> tapsView?.pattern = null
            TapRecorder.Event.TooShort -> answer("At least ${TapPattern.MIN_TAPS} taps. Tap a little harder if some were missed.", problem = true)
            is TapRecorder.Event.Again -> answer("Got it: ${event.pattern.spoken}. Now the same again.")
            is TapRecorder.Event.Different -> answer("This time: ${event.pattern.spoken}. Tap that again, or start over.", problem = true)
            is TapRecorder.Event.Done -> {
                answer("")
                taps = event.pattern
                stopRecording()
                refresh()
            }
        }
    }

    private fun answer(s: String, problem: Boolean = false) {
        message.performHapticFeedback(if (problem) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.CONFIRM)
        // The vibration must not count as a tap.
        tapRecorder?.cancel(VIBRATION_MS)
        say(s, problem)
    }

    private fun stopRecording() {
        if (tapRecorder != null) {
            tapRecorder = null
            tapSource.stop()
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        if (recorder == null) return
        recorder = null
        motion.stop()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun onMotion(s: MotionSample) {
        val event = recorder?.onSample(s) ?: return
        message.performHapticFeedback(
            if (event is MotionRecorder.Event.Taken || event is MotionRecorder.Event.Done) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.REJECT)
        when (event) {
            is MotionRecorder.Event.Taken -> say("${event.count} of ${MotionTemplate.TAKES}. Hold still, then the same again.")
            MotionRecorder.Event.Different -> say("That was too different. Try the same movement again.", problem = true)
            is MotionRecorder.Event.IsBuiltIn ->
                say("That is “${event.motion.label}”. Choose it above, or make a different movement.", problem = true)
            is MotionRecorder.Event.Done -> {
                template = event.template
                stopRecording()
                refresh()
            }
        }
    }

    private fun buildActions(page: LinearLayout) {
        page.section("Do")
        val a = action
        fun simple(x: Action, name: String) = tile(this, DotIcons.of(x), name, a == x) { choose(x) }
        val tiles = mutableListOf(
            tile(this, DotIcons.app, (a as? Action.OpenApp)?.appName ?: "Open app", a is Action.OpenApp) { pickApp() },
            simple(Action.Flashlight, "Flashlight"),
            simple(Action.Screenshot, "Screenshot"),
            simple(Action.PlayPause, "Play / pause"),
            simple(Action.NextTrack, "Next track"),
            simple(Action.LockScreen, "Lock screen"),
            simple(Action.CycleSound, "Next sound mode"),
            tile(this, DotIcons.setSound, (a as? Action.SetSound)?.mode?.label ?: "Set sound mode", a is Action.SetSound) { pickSound() },
            simple(Action.BatterySaverSettings, "Battery saver"),
        )
        // First, because it opens everything that Rose can do.
        if (RoseLink.installed(this) || a is Action.Rose) tiles.add(0, tile(this, DotIcons.rose, "Rose macro", a is Action.Rose) { pickRose() })
        page.grid(tiles)
        val note = when {
            a is Action.Rose -> a.title + if (a.asks) ". The phone vibrates and waits 3 seconds first. Touch the screen to stop it." else ""
            a == Action.CycleSound -> "Ring, vibrate, silent, in turn."
            a == Action.BatterySaverSettings -> "Opens the settings screen. Android does not let an app switch battery saver itself."
            else -> null
        }
        note?.let { page.stack(text(this, it, 14f, Palette.GREY), 14) }
        if (a != null) page.stack(card(this).apply {
            addView(choice("Works on the lock screen", "Without unlocking, so for anyone who holds the phone.", whenLocked) { whenLocked = it })
        }, 14)
    }

    private fun pickRose() {
        if (!RoseLink.allowed(this)) {
            AlertDialog.Builder(this).setMessage(RoseLink.NOT_ALLOWED).setPositiveButton("OK", null).show()
            return
        }
        runCatching { startActivityForResult(RoseLink.picker(), PICK_ROSE) }
    }

    @Deprecated("The replacement needs AndroidX.")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == PICK_ROSE && result == RESULT_OK && data != null) RoseLink.chosen(data)?.let(::choose)
    }

    private fun choose(a: Action) {
        // What cannot be undone starts without the lock screen, whatever was chosen for another action.
        if (a.asks != action?.asks) whenLocked = !a.asks
        action = a
        stopRecording()
        refresh()
    }

    private fun say(s: String, problem: Boolean = false) {
        message.text = s
        message.setTextColor(if (problem) Palette.RED else Palette.WHITE)
    }

    private fun update() {
        patternView?.pattern = pattern
        val t = trigger
        val problem = t?.let { PresetRules.check(it, existing?.id, store.presets) }
        val next = if (action == null) " Now choose what it does." else ""
        when (problem) {
            null -> say(when {
                recorder != null -> "Recording. Make the movement now."
                tapRecorder != null -> "Listening. Tap the back of the phone now."
                kind == Kind.TAPS -> if (t == null) "Nothing recorded yet." else "Recorded: ${taps?.spoken}.$next"
                t == null -> if (motion.supported) "Nothing recorded yet." else "This phone has no gyroscope, so motions do not work."
                kind == Kind.OWN -> "Recorded.$next"
                kind == Kind.BUILT_IN -> "No other preset uses this motion.$next"
                else -> "This pattern is free.$next"
            })
            Problem.TooShort -> say("At least ${PresetRules.MIN_STEPS} steps.")
            Problem.TooLong -> say("At most ${PresetRules.MAX_STEPS} steps.", true)
            is Problem.Duplicate -> say("${name(problem.of)} already has this pattern.", true)
            is Problem.BlocksLonger ->
                say("${name(problem.longer)} starts with this pattern (${problem.longer.pattern?.spoken}), so it could never be finished.", true)
            is Problem.BlockedByShorter ->
                say("${name(problem.shorter)} runs first (${problem.shorter.pattern?.spoken}), so this pattern could never be finished.", true)
            is Problem.SameMotion -> say(if (kind == Kind.TAPS) "${name(problem.other)} already has this rhythm." else if (kind == Kind.OWN) "Too much like the movement of ${name(problem.other)}. Record a different one."
                else "${name(problem.other)} already has this motion.", true)
        }
        saveButton.isEnabled = t != null && problem == null && action != null && recorder == null && tapRecorder == null
        saveButton.alpha = if (saveButton.isEnabled) 1f else 0.4f
    }

    private fun name(p: Preset) = "“${p.action.label}”" + if (p.enabled) "" else " (disabled)"

    private fun save() {
        val a = action ?: return
        val t = trigger ?: return
        if (PresetRules.check(t, existing?.id, store.presets) != null) return
        store.save(Preset(existing?.id ?: UUID.randomUUID().toString(), t, a, existing?.enabled ?: true, whenLocked))
        finish()
    }

    private fun confirmDelete(p: Preset) {
        AlertDialog.Builder(this)
            .setMessage("Delete “${p.action.label}”?")
            .setPositiveButton("Delete") { _, _ ->
                store.delete(p.id)
                finish()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickSound() {
        val modes = SoundMode.entries
        val labels = modes.map { if (it == SoundMode.SILENT) "Silent (turns on Do Not Disturb, needs its access)" else it.label }
        AlertDialog.Builder(this)
            .setTitle("Sound mode")
            .setItems(labels.toTypedArray()) { _, i -> choose(Action.SetSound(modes[i])) }
            .show()
    }

    private class App(val action: Action.OpenApp, val icon: Drawable)

    private fun pickApp() {
        thread {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = packageManager.queryIntentActivities(launcher, 0)
                .filter { it.activityInfo.packageName != packageName }
                .distinctBy { it.activityInfo.packageName }
                .map { App(Action.OpenApp(it.activityInfo.packageName, it.loadLabel(packageManager).toString()), it.loadIcon(packageManager)) }
                .sortedBy { it.action.appName.lowercase() }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                AlertDialog.Builder(this)
                    .setTitle("Open app")
                    .setAdapter(AppList(apps)) { _, i -> choose(apps[i].action) }
                    .show()
            }
        }
    }

    private inner class AppList(private val apps: List<App>) : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(i: Int) = apps[i]
        override fun getItemId(i: Int) = i.toLong()

        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val v = old as? TextView ?: text(this@EditPresetActivity, "", 16f).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(56)
                setPadding(dp(24), 0, dp(24), 0)
                compoundDrawablePadding = dp(16)
            }
            v.text = apps[i].action.appName
            apps[i].icon.setBounds(0, 0, dp(36), dp(36))
            v.setCompoundDrawablesRelative(apps[i].icon, null, null, null)
            return v
        }
    }

    companion object {
        const val EXTRA_ID = "id"
        private const val PICK_ROSE = 1
        private const val VIBRATION_MS = 400L
    }
}
