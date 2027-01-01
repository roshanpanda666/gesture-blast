package dev.gestureblast.ui

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.Switch
import android.widget.TextView
import dev.gestureblast.PresetStore
import dev.gestureblast.core.Action
import dev.gestureblast.core.BuiltInMotion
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
class EditPresetActivity : KeyPageActivity("Preset") {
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
        existing?.let { load(it.trigger); action = it.action }
        savedInstanceState?.let { state ->
            state.getString("trigger")?.let(PresetCodec::decode)?.firstOrNull()?.let { load(it.trigger) }
            state.getString("action")?.let(PresetCodec::decode)?.firstOrNull()?.let { action = it.action }
            state.getString("pattern")?.let(Pattern::parse)?.let { pattern = it }
            taps = state.getString("taps")?.let(TapPattern::parse)
            kind = Kind.entries[state.getInt("kind")]
            anyTime = state.getBoolean("anyTime")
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

    override fun build(page: LinearLayout) {
        page.stack(text(this, "Gesture", 17f), 20)
        choice(page, "Volume pattern", "In the widget, with volume up and down", kind == Kind.VOLUME) { use(Kind.VOLUME) }
        for (m in BuiltInMotion.entries) {
            choice(page, m.label, m.how, kind == Kind.BUILT_IN && builtIn == m) {
                builtIn = m
                use(Kind.BUILT_IN)
            }
        }
        choice(page, "My own movement", "Move the phone in any direction, and record it", kind == Kind.OWN) { use(Kind.OWN) }
        choice(page, "Taps on the back", "Your own rhythm, such as ••  •••  ••", kind == Kind.TAPS) { use(Kind.TAPS) }

        patternView = null
        tapsView = null
        message = text(this, "", 14f).apply {
            minLines = 2
            accessibilityLiveRegion = TextView.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        when (kind) {
            Kind.VOLUME -> buildPattern(page)
            Kind.BUILT_IN -> page.stack(message, 12)
            Kind.OWN -> buildRecording(page)
            Kind.TAPS -> buildTaps(page)
        }
        if (kind != Kind.VOLUME) buildAnyTime(page)

        buildActions(page)
        saveButton = button(this, "Save", strong = true, ::save)
        page.stack(saveButton, 28)
        existing?.let { p -> page.stack(button(this, "Delete") { confirmDelete(p) }) }
        update()
    }

    private fun use(k: Kind) {
        stopRecording()
        // A recorded movement is easier to make by accident than the built-in ones.
        if (k != kind) anyTime = k == Kind.BUILT_IN
        kind = k
        refresh()
    }

    private fun buildPattern(page: LinearLayout) {
        page.stack(text(this, "Enter it with the volume keys or the buttons, ${PresetRules.MIN_STEPS} to ${PresetRules.MAX_STEPS} steps.",
            14f, Palette.GREY), 16)
        val view = PatternView(this, 4f)
        patternView = view
        page.stack(card(this).apply {
            minimumHeight = dp(64)
            addView(view)
        })
        page.stack(message, 8)
        val keys = row(this)
        keys.beside(button(this, "▲ Up") { add(VolumeKey.UP) }, 1f)
        keys.beside(button(this, "▼ Down") { add(VolumeKey.DOWN) }, 1f, 8)
        keys.beside(button(this, "Undo") { change(pattern.dropLast()) }, 1f, 8)
        page.stack(keys, 4)
    }

    private fun buildRecording(page: LinearLayout) {
        page.stack(card(this).apply {
            addView(text(context, "Hold the phone still, make one clear movement, and hold it still again. Three times, the same way. " +
                "Later, hold the phone as you do now.", 14f, Palette.GREY))
            stack(message, 12)
            val label = if (recorder != null) "Stop" else if (template != null) "Record again" else "Record"
            stack(button(context, label, strong = template == null && recorder == null) {
                if (recorder == null) startRecording() else stopRecording()
                refresh()
            }, 12)
        }, 16)
    }

    private fun buildTaps(page: LinearLayout) {
        page.stack(card(this).apply {
            addView(text(context, "Hold the phone as usual and tap its back with a finger: ${TapPattern.MIN_TAPS} to ${TapPattern.MAX_TAPS} taps, with a " +
                "clear pause between groups. Then wait a second, and tap the same rhythm again.", 14f, Palette.GREY))
            tapsView = TapsView(context, 3f, live = tapRecorder != null).also {
                it.pattern = taps.takeIf { tapRecorder == null }
                stack(it, 16)
            }
            stack(message, 12)
            val label = if (tapRecorder != null) "Stop" else if (taps != null) "Record again" else "Record"
            stack(button(context, label, strong = taps == null && tapRecorder == null) {
                if (tapRecorder == null) startTapping() else stopRecording()
                refresh()
            }, 12)
        }, 16)
    }

    private fun buildAnyTime(page: LinearLayout) {
        page.stack(row(this).apply {
            val info = column(context)
            info.addView(text(context, "Works any time", 15f))
            info.stack(text(context, "While the screen is on, without opening the widget first. Uses some battery.", 13f, Palette.GREY), 2)
            beside(info, 1f)
            beside(Switch(context).apply {
                isChecked = anyTime
                minHeight = dp(48)
                contentDescription = "Works any time"
                setOnCheckedChangeListener { _, on -> anyTime = on }
            }, startDp = 12)
        }, 12)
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
        page.stack(text(this, "Action", 17f), 28)
        val a = action
        choice(page, "Open app", (a as? Action.OpenApp)?.appName, a is Action.OpenApp) { pickApp() }
        choice(page, "Next sound mode", "Ring, vibrate, silent", a == Action.CycleSound) { choose(Action.CycleSound) }
        choice(page, "Set sound mode", (a as? Action.SetSound)?.mode?.label, a is Action.SetSound) { pickSound() }
        choice(page, "Flashlight", "On or off", a == Action.Flashlight) { choose(Action.Flashlight) }
        choice(page, "Play / pause", null, a == Action.PlayPause) { choose(Action.PlayPause) }
        choice(page, "Next track", null, a == Action.NextTrack) { choose(Action.NextTrack) }
        choice(page, "Screenshot", null, a == Action.Screenshot) { choose(Action.Screenshot) }
        choice(page, "Lock screen", null, a == Action.LockScreen) { choose(Action.LockScreen) }
        choice(page, "Battery saver settings", "Opens the settings screen. Android does not let an app switch battery saver itself.",
            a == Action.BatterySaverSettings) { choose(Action.BatterySaverSettings) }
        if (RoseLink.installed(this) || a is Action.Rose) {
            choice(page, "Rose macro", (a as? Action.Rose)?.title ?: "Send your location, call someone, play a song, and more", a is Action.Rose) { pickRose() }
        }
        if (a?.asks == true) page.stack(text(this, "The widget shows it for 3 seconds first. Touch the screen to stop it.", 14f, Palette.GREY), 8)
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

    private fun choice(page: LinearLayout, title: String, detail: String?, selected: Boolean, onClick: () -> Unit) {
        page.stack(RadioButton(this).apply {
            text = if (detail == null) title else "$title\n$detail"
            textSize = 15f
            setTextColor(if (selected) Palette.WHITE else Palette.GREY)
            minHeight = dp(48)
            isChecked = selected
            setPadding(dp(10), dp(6), 0, dp(6))
            setOnClickListener {
                // Only the real choice marks it; a picker can still be cancelled.
                isChecked = selected
                onClick()
            }
        }, 2)
    }

    private fun choose(a: Action) {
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
        val next = if (action == null) " Now choose an action." else ""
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
        store.save(Preset(existing?.id ?: UUID.randomUUID().toString(), t, a, existing?.enabled ?: true))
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

    private fun pickApp() {
        thread {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = packageManager.queryIntentActivities(launcher, 0)
                .map { Action.OpenApp(it.activityInfo.packageName, it.loadLabel(packageManager).toString()) }
                .filter { it.packageName != packageName }
                .distinctBy { it.packageName }
                .sortedBy { it.appName.lowercase() }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                AlertDialog.Builder(this)
                    .setTitle("Open app")
                    .setItems(apps.map { it.appName }.toTypedArray()) { _, i -> choose(apps[i]) }
                    .show()
            }
        }
    }

    companion object {
        const val EXTRA_ID = "id"
        private const val PICK_ROSE = 1
        private const val VIBRATION_MS = 400L
    }
}
