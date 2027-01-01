package dev.gestureblast.ui

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import dev.gestureblast.PresetStore
import dev.gestureblast.core.Action
import dev.gestureblast.core.Pattern
import dev.gestureblast.core.Preset
import dev.gestureblast.core.PresetCodec
import dev.gestureblast.core.PresetRules
import dev.gestureblast.core.PresetRules.Problem
import dev.gestureblast.core.SoundMode
import dev.gestureblast.core.VolumeKey
import dev.gestureblast.service.VolumeEvent
import java.util.UUID
import kotlin.concurrent.thread

/** Adds a preset, or edits the one with [EXTRA_ID]. */
class EditPresetActivity : KeyPageActivity("Preset") {
    private val store by lazy { PresetStore(this) }
    private var existing: Preset? = null
    private var pattern = Pattern.EMPTY
    private var action: Action? = null

    private lateinit var patternView: PatternView
    private lateinit var message: TextView
    private lateinit var saveButton: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        existing = intent.getStringExtra(EXTRA_ID)?.let { id -> store.presets.find { it.id == id } }
        pattern = savedInstanceState?.getString("pattern")?.let(Pattern::parse) ?: existing?.pattern ?: Pattern.EMPTY
        action = savedInstanceState?.getString("action")?.let(PresetCodec::decode)?.firstOrNull()?.action ?: existing?.action
        refresh()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("pattern", pattern.toString())
        // The codec stores whole presets; the pattern in this one is only a placeholder.
        action?.let { out.putString("action", PresetCodec.encode(listOf(Preset("state", PresetRules.defaults[0].pattern, it)))) }
    }

    override fun onVolume(e: VolumeEvent) {
        if (e.pressed) add(e.key)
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
        page.stack(text(this, "Pattern", 17f), 20)
        page.stack(text(this, "Enter it with the volume keys or the buttons, ${PresetRules.MIN_STEPS} to ${PresetRules.MAX_STEPS} steps.",
            14f, Palette.GREY), 4)
        patternView = PatternView(this, 4f)
        page.stack(card(this).apply {
            minimumHeight = dp(64)
            addView(patternView)
        })
        message = text(this, "", 14f).apply {
            minLines = 2
            accessibilityLiveRegion = TextView.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        page.stack(message, 8)
        val keys = row(this)
        keys.beside(button(this, "▲ Up") { add(VolumeKey.UP) }, 1f)
        keys.beside(button(this, "▼ Down") { add(VolumeKey.DOWN) }, 1f, 8)
        keys.beside(button(this, "Undo") { change(pattern.dropLast()) }, 1f, 8)
        page.stack(keys, 4)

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

        saveButton = button(this, "Save", strong = true, ::save)
        page.stack(saveButton, 28)
        existing?.let { p -> page.stack(button(this, "Delete") { confirmDelete(p) }) }
        update()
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
        refresh()
    }

    private fun update() {
        patternView.pattern = pattern
        val problem = PresetRules.check(pattern, existing?.id, store.presets)
        message.text = when (problem) {
            null -> if (action == null) "Now choose an action." else "This pattern is free."
            Problem.TooShort -> "At least ${PresetRules.MIN_STEPS} steps."
            Problem.TooLong -> "At most ${PresetRules.MAX_STEPS} steps."
            is Problem.Duplicate -> "${name(problem.of)} already has this pattern."
            is Problem.BlocksLonger ->
                "${name(problem.longer)} starts with this pattern (${problem.longer.pattern.spoken}), so it could never be finished."
            is Problem.BlockedByShorter ->
                "${name(problem.shorter)} runs first (${problem.shorter.pattern.spoken}), so this pattern could never be finished."
        }
        val conflict = problem != null && problem != Problem.TooShort
        message.setTextColor(if (conflict) Palette.RED else Palette.GREY)
        saveButton.isEnabled = problem == null && action != null
        saveButton.alpha = if (saveButton.isEnabled) 1f else 0.4f
    }

    private fun name(p: Preset) = "“${p.action.label}”" + if (p.enabled) "" else " (disabled)"

    private fun save() {
        val a = action ?: return
        if (PresetRules.check(pattern, existing?.id, store.presets) != null) return
        store.save(Preset(existing?.id ?: UUID.randomUUID().toString(), pattern, a, existing?.enabled ?: true))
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
    }
}
