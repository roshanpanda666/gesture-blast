package dev.gestureblast

import android.content.Context
import dev.gestureblast.core.Preset
import dev.gestureblast.core.PresetCodec
import dev.gestureblast.core.PresetRules

class PresetStore(context: Context) {
    private val prefs = context.getSharedPreferences("blast", Context.MODE_PRIVATE)

    /** The defaults until the user changes something. Deleting every preset leaves none. */
    var presets: List<Preset>
        get() = prefs.getString("presets", null)?.let(PresetCodec::decode) ?: PresetRules.defaults
        set(value) = prefs.edit().putString("presets", PresetCodec.encode(value)).apply()

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(value) = prefs.edit().putBoolean("onboarded", value).apply()

    /** Replaces the preset with the same id, or adds a new one at the end. */
    fun save(preset: Preset) {
        val now = presets
        presets = if (now.any { it.id == preset.id }) now.map { if (it.id == preset.id) preset else it } else now + preset
    }

    fun delete(id: String) {
        presets = presets.filter { it.id != id }
    }
}
