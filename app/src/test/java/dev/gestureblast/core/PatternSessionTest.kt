package dev.gestureblast.core

import dev.gestureblast.core.PatternSession.Expiry
import dev.gestureblast.core.VolumeKey.DOWN
import dev.gestureblast.core.VolumeKey.UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

internal fun preset(pattern: String, action: Action = Action.Flashlight, enabled: Boolean = true) =
    Preset("id-$pattern", Pattern.parse(pattern)!!, action, enabled)

class PatternSessionTest {
    private val flash = preset("UU")
    private val sound = preset("UDD", Action.CycleSound)
    private val off = preset("DD", Action.LockScreen, enabled = false)
    private val all = listOf(flash, sound, off)

    private fun match(s: String) = PatternMatcher.match(Pattern.parse(s)!!, all)

    @Test fun `exact pattern matches`() {
        assertEquals(MatchResult.Match(flash), match("UU"))
        assertEquals(MatchResult.Match(sound), match("UDD"))
    }

    @Test fun `start of a pattern is partial`() {
        assertEquals(MatchResult.Partial, match(""))
        assertEquals(MatchResult.Partial, match("U"))
        assertEquals(MatchResult.Partial, match("UD"))
    }

    @Test fun `no match as soon as no pattern can be reached`() {
        assertEquals(MatchResult.None, match("UDU"))
        assertEquals(MatchResult.None, match("UUU"))
    }

    @Test fun `disabled presets do not match, not even partly`() {
        assertEquals(MatchResult.None, match("D"))
        assertEquals(MatchResult.None, match("DD"))
    }

    @Test fun `without presets nothing matches`() {
        assertEquals(MatchResult.None, PatternMatcher.match(Pattern.EMPTY, emptyList()))
        assertEquals(MatchResult.None, PatternMatcher.match(Pattern(listOf(UP)), emptyList()))
    }

    @Test fun `steps add up to a match`() {
        val s = PatternSession(all, 0)
        assertEquals(MatchResult.Partial, s.press(UP, 100)); s.release(UP)
        assertEquals(MatchResult.Partial, s.press(DOWN, 200)); s.release(DOWN)
        assertEquals("UD", s.entered.toString())
        assertEquals(MatchResult.Match(sound), s.press(DOWN, 300))
    }

    @Test fun `overlapping presses are separate steps`() {
        val s = PatternSession(all, 0)
        s.press(UP, 100)
        s.press(DOWN, 130)
        s.release(UP)
        s.release(DOWN)
        assertEquals(MatchResult.Match(sound), s.press(DOWN, 200))
    }

    @Test fun `times out exactly at the limit`() {
        val s = PatternSession(all, 1000, timeoutMs = 3000)
        assertEquals(4000, s.deadlineMs)
        assertNull(s.expiry(3999))
        assertEquals(Expiry.TIMED_OUT, s.expiry(4000))
    }

    @Test fun `each step restarts the timeout`() {
        val s = PatternSession(all, 0, timeoutMs = 3000)
        s.press(UP, 2999)
        assertEquals(5999, s.deadlineMs)
        assertNull(s.expiry(5998))
        assertEquals(Expiry.TIMED_OUT, s.expiry(5999))
    }

    @Test fun `a release does not restart the timeout`() {
        val s = PatternSession(all, 0, timeoutMs = 3000)
        s.press(UP, 100)
        s.release(UP)
        assertEquals(3100, s.deadlineMs)
    }

    @Test fun `holding both keys gives up early`() {
        val s = PatternSession(all, 0, timeoutMs = 3000, holdBothMs = 600)
        s.press(UP, 100)
        s.press(DOWN, 200)
        assertEquals(800, s.deadlineMs)
        assertNull(s.expiry(799))
        assertEquals(Expiry.HELD_BOTH, s.expiry(800))
    }

    @Test fun `releasing one key ends the hold`() {
        val s = PatternSession(all, 0, timeoutMs = 3000, holdBothMs = 600)
        s.press(UP, 100)
        s.press(DOWN, 200)
        s.release(UP)
        assertNull(s.expiry(800))
        assertEquals(3200, s.deadlineMs)
    }

    @Test fun `holding one key is not a hold of both`() {
        val s = PatternSession(all, 0, timeoutMs = 3000, holdBothMs = 600)
        s.press(UP, 100)
        assertNull(s.expiry(2000))
    }
}
