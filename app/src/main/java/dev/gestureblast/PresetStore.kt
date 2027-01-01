package dev.gestureblast

import android.content.Context
import android.content.SharedPreferences
import dev.gestureblast.core.MotionClassifier
import dev.gestureblast.core.MotionProfile
import dev.gestureblast.core.Preset
import dev.gestureblast.core.PresetCodec
import dev.gestureblast.core.PresetRules
import dev.gestureblast.core.Sensitivity

class PresetStore(context: Context) {
    private val prefs = context.getSharedPreferences("blast", Context.MODE_PRIVATE)

    /** The defaults until the user changes something. Deleting every preset leaves none. */
    var presets: List<Preset>
        get() = prefs.getString("presets", null)?.let(PresetCodec::decode) ?: PresetRules.defaults
        set(value) = prefs.edit().putString("presets", PresetCodec.encode(value)).apply()

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(value) = prefs.edit().putBoolean("onboarded", value).apply()

    /** Whether the user switched all gestures off for now. */
    var paused: Boolean
        get() = prefs.getBoolean("paused", false)
        set(value) = prefs.edit().putBoolean("paused", value).apply()

    /** Whether motions and taps are ignored while the proximity sensor is covered. */
    var pocketGuard: Boolean
        get() = prefs.getBoolean("pocket_guard", true)
        set(value) = prefs.edit().putBoolean("pocket_guard", value).apply()

    var sensitivity: Sensitivity
        get() = prefs.getString("sensitivity", null).let { s -> Sensitivity.entries.find { it.name == s } } ?: Sensitivity.NORMAL
        set(value) = prefs.edit().putString("sensitivity", value.name).apply()

    /** The user's own shakes, chops and twists; null until they were taught. */
    var profile: MotionProfile?
        get() = prefs.getString("motion_profile", null)?.let(MotionProfile::decode)
        set(value) = prefs.edit().putString("motion_profile", value?.encode()).apply()

    fun classifier() = MotionClassifier(sensitivity, profile)

    private var watcher: SharedPreferences.OnSharedPreferenceChangeListener? = null

    /** Calls [onChange] after every change, until it is set to null. */
    fun watch(onChange: (() -> Unit)?) {
        watcher?.let(prefs::unregisterOnSharedPreferenceChangeListener)
        // The system keeps only a weak reference, so this has to stay in a field.
        watcher = onChange?.let { f -> SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> f() } }
        watcher?.let(prefs::registerOnSharedPreferenceChangeListener)
    }

    /** Replaces the preset with the same id, or adds a new one at the end. */
    fun save(preset: Preset) {
        val now = presets
        presets = if (now.any { it.id == preset.id }) now.map { if (it.id == preset.id) preset else it } else now + preset
    }

    fun delete(id: String) {
        presets = presets.filter { it.id != id }
    }
}
