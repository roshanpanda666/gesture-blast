package dev.gestureblast.core

sealed interface MatchResult {
    /** At least one preset can still be reached. */
    data object Partial : MatchResult
    data class Match(val preset: Preset) : MatchResult
    data object None : MatchResult
}

object PatternMatcher {
    /** No pattern is the start of another (see [PresetRules]), so a match is final at once. */
    fun match(entered: Pattern, presets: List<Preset>): MatchResult {
        val enabled = presets.filter { it.enabled }
        enabled.find { it.pattern == entered }?.let { return MatchResult.Match(it) }
        return if (enabled.any { it.pattern?.startsWith(entered) == true }) MatchResult.Partial else MatchResult.None
    }
}

/**
 * One opening of the widget: the presses so far, and when to give up.
 *
 * A step counts when its key goes down, so overlapping presses from two fingers are two steps.
 *
 * @param timeoutMs how long to wait for the first step, and for each next one
 * @param holdBothMs after both keys are held this long, the user wants Android's shortcut instead
 */
class PatternSession(
    private val presets: List<Preset>,
    openedAtMs: Long,
    val timeoutMs: Long = 3000,
    private val holdBothMs: Long = 600,
) {
    enum class Expiry { TIMED_OUT, HELD_BOTH }

    var entered = Pattern.EMPTY
        private set

    private val held = mutableSetOf<VolumeKey>()
    private var bothSince: Long? = null
    private var idleSince = openedAtMs

    /** When [expiry] has to be asked next. */
    val deadlineMs: Long
        get() = minOf(idleSince + timeoutMs, bothSince?.plus(holdBothMs) ?: Long.MAX_VALUE)

    /** Null while the session goes on. */
    fun expiry(tMs: Long): Expiry? {
        val both = bothSince
        return when {
            both != null && tMs >= both + holdBothMs -> Expiry.HELD_BOTH
            tMs >= idleSince + timeoutMs -> Expiry.TIMED_OUT
            else -> null
        }
    }

    fun press(key: VolumeKey, tMs: Long): MatchResult {
        held += key
        bothSince = if (held.size == VolumeKey.entries.size) tMs else null
        idleSince = tMs
        entered += key
        return PatternMatcher.match(entered, presets)
    }

    /** The user is moving the phone, so the time to enter something starts again. */
    fun keepOpen(tMs: Long) {
        idleSince = tMs
    }

    fun release(key: VolumeKey) {
        held -= key
        bothSince = null
    }
}
