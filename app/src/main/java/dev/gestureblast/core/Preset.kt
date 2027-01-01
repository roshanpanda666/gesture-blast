package dev.gestureblast.core

enum class SoundMode(val label: String) { RING("Ring"), VIBRATE("Vibrate"), SILENT("Silent") }

sealed interface Action {
    val label: String

    /** Whether the user gets a moment to stop it, because it cannot be undone. */
    val asks: Boolean get() = false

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

    /** A macro of the Rose Voice app, such as sending the location to someone. */
    data class Rose(val macro: String, val title: String, override val asks: Boolean, val args: Map<String, String>) : Action {
        override val label get() = title
    }
}

/** What starts an action. */
sealed interface Trigger {
    data class Volume(val pattern: Pattern) : Trigger

    /** A trigger by moving or tapping the phone. */
    sealed interface Moving : Trigger {
        /** Whether it works whenever the screen is on, or only while the widget is open. */
        val anyTime: Boolean
    }
    data class Motion(val motion: BuiltInMotion, override val anyTime: Boolean) : Moving
    data class Recorded(val template: MotionTemplate, override val anyTime: Boolean) : Moving
    data class Taps(val pattern: TapPattern, override val anyTime: Boolean) : Moving
}

data class Preset(
    val id: String,
    val trigger: Trigger,
    val action: Action,
    val enabled: Boolean = true,
    /** Whether it works on the lock screen too, where anyone who holds the phone can use it. */
    val whenLocked: Boolean = !action.asks,
) {
    constructor(id: String, pattern: Pattern, action: Action, enabled: Boolean = true) :
        this(id, Trigger.Volume(pattern), action, enabled)

    /** Null for a motion. */
    val pattern: Pattern? get() = (trigger as? Trigger.Volume)?.pattern
}

/** The presets that work now: the enabled ones, and while the phone is [locked] only those allowed there. */
fun List<Preset>.usable(locked: Boolean) = filter { it.enabled && (it.whenLocked || !locked) }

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
        /** [other] has this motion or rhythm, or a recorded movement that is too much like it. */
        data class SameMotion(val other: Preset) : Problem
    }

    /**
     * Checks [pattern] for the preset [id] (null for a new one) against all the other presets.
     * Disabled ones count too, so that enabling a preset can never cause a conflict.
     */
    fun check(trigger: Trigger, id: String?, presets: List<Preset>): Problem? = when (trigger) {
        is Trigger.Volume -> check(trigger.pattern, id, presets)
        is Trigger.Motion -> presets.find { it.id != id && (it.trigger as? Trigger.Motion)?.motion == trigger.motion }
        is Trigger.Taps -> presets.find { it.id != id && (it.trigger as? Trigger.Taps)?.pattern == trigger.pattern }
        is Trigger.Recorded -> presets.find {
            it.id != id && it.trigger is Trigger.Recorded && it.trigger.template.clashesWith(trigger.template)
        }
    }.let { if (it is Preset) Problem.SameMotion(it) else it as Problem? }

    fun check(pattern: Pattern, id: String?, presets: List<Preset>): Problem? {
        if (pattern.size < MIN_STEPS) return Problem.TooShort
        if (pattern.size > MAX_STEPS) return Problem.TooLong
        val others = presets.filter { it.id != id }
        others.find { it.pattern == pattern }?.let { return Problem.Duplicate(it) }
        others.find { p -> p.pattern?.let(pattern::startsWith) == true }?.let { return Problem.BlockedByShorter(it) }
        others.find { it.pattern?.startsWith(pattern) == true }?.let { return Problem.BlocksLonger(it) }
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
