package dev.gestureblast.core

enum class SoundMode(val label: String) { RING("Ring"), VIBRATE("Vibrate"), SILENT("Silent") }

sealed interface Action {
    val label: String

    data class OpenApp(val packageName: String, val appName: String) : Action {
        override val label get() = "Open $appName"
    }
    data object CycleSound : Action { override val label = "Next sound mode" }
    data class SetSound(val mode: SoundMode) : Action { override val label get() = "Sound: ${mode.label}" }
    data object Flashlight : Action { override val label = "Flashlight" }
    data object PlayPause : Action { override val label = "Play / pause" }
    data object NextTrack : Action { override val label = "Next track" }
    data object Screenshot : Action { override val label = "Screenshot" }
    data object LockScreen : Action { override val label = "Lock screen" }
    data object BatterySaverSettings : Action { override val label = "Battery saver settings" }
}

data class Preset(val id: String, val pattern: Pattern, val action: Action, val enabled: Boolean = true)

/**
 * The mode after [now]. Android allows entering and leaving silent only with Do Not Disturb access,
 * so without it ([canSilence] false) silent is skipped.
 */
fun nextSoundMode(now: SoundMode, canSilence: Boolean): SoundMode = when (now) {
    SoundMode.RING -> SoundMode.VIBRATE
    SoundMode.VIBRATE -> if (canSilence) SoundMode.SILENT else SoundMode.RING
    SoundMode.SILENT -> SoundMode.RING
}

object PresetRules {
    const val MIN_STEPS = 2
    const val MAX_STEPS = 8

    sealed interface Problem {
        data object TooShort : Problem
        data object TooLong : Problem
        data class Duplicate(val of: Preset) : Problem
        /** The new pattern would fire before [longer] could be finished. */
        data class BlocksLonger(val longer: Preset) : Problem
        /** [shorter] would fire before the new pattern could be finished. */
        data class BlockedByShorter(val shorter: Preset) : Problem
    }

    /**
     * Checks [pattern] for the preset [id] (null for a new one) against all the other presets.
     * Disabled ones count too, so that enabling a preset can never cause a conflict.
     */
    fun check(pattern: Pattern, id: String?, presets: List<Preset>): Problem? {
        if (pattern.size < MIN_STEPS) return Problem.TooShort
        if (pattern.size > MAX_STEPS) return Problem.TooLong
        val others = presets.filter { it.id != id }
        others.find { it.pattern == pattern }?.let { return Problem.Duplicate(it) }
        others.find { pattern.startsWith(it.pattern) }?.let { return Problem.BlockedByShorter(it) }
        others.find { it.pattern.startsWith(pattern) }?.let { return Problem.BlocksLonger(it) }
        return null
    }

    /** UUD, DUU and DDU are left free, as starts for the user's own patterns. */
    val defaults: List<Preset> = listOf(
        "UUU" to Action.Flashlight,
        "DDD" to Action.CycleSound,
        "UDU" to Action.PlayPause,
        "UDD" to Action.NextTrack,
        "DUD" to Action.Screenshot,
    ).map { (pattern, action) -> Preset("default-$pattern", Pattern.parse(pattern)!!, action) }
}
