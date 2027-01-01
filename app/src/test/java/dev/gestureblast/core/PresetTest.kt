package dev.gestureblast.core

import dev.gestureblast.core.PresetRules.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetTest {
    private val uud = preset("UUD")
    private val dd = preset("DD", Action.LockScreen, enabled = false)
    private val presets = listOf(uud, dd)

    private fun check(s: String, id: String? = null) = PresetRules.check(Pattern.parse(s)!!, id, presets)

    @Test fun `a free pattern is fine`() {
        assertNull(check("UUU"))
        assertNull(check("DU"))
        assertNull(check("UDUDUDUD"))
    }

    @Test fun `length limits`() {
        assertEquals(Problem.TooShort, check(""))
        assertEquals(Problem.TooShort, check("U"))
        assertEquals(Problem.TooLong, check("UDUDUDUDU"))
    }

    @Test fun `duplicates are refused`() = assertEquals(Problem.Duplicate(uud), check("UUD"))

    @Test fun `a pattern that starts another is refused`() = assertEquals(Problem.BlocksLonger(uud), check("UU"))

    @Test fun `a pattern that another one starts is refused`() =
        assertEquals(Problem.BlockedByShorter(uud), check("UUDU"))

    @Test fun `disabled presets count too`() {
        assertEquals(Problem.Duplicate(dd), check("DD"))
        assertEquals(Problem.BlockedByShorter(dd), check("DDU"))
    }

    @Test fun `a preset does not conflict with itself`() {
        assertNull(check("UUD", uud.id))
        assertNull(check("UU", uud.id))
        assertNull(check("UUDD", uud.id))
        assertEquals(Problem.Duplicate(dd), check("DD", uud.id))
    }

    @Test fun `defaults are valid, distinct and enabled`() {
        val d = PresetRules.defaults
        assertEquals(d.size, d.map { it.id }.toSet().size)
        for (p in d) {
            assertNull(p.toString(), PresetRules.check(p.trigger, p.id, d))
            assertTrue(p.enabled)
        }
    }

    @Test fun `defaults leave room for more`() {
        for (s in listOf("UUD", "DUU", "DDU")) {
            assertNull(PresetRules.check(Pattern.parse(s)!!, null, PresetRules.defaults))
        }
    }

    @Test fun `patterns parse and print`() {
        assertEquals("UDU", Pattern.parse("UDU").toString())
        assertEquals("up, down", Pattern.parse("UD")!!.spoken)
        assertNull(Pattern.parse("UX"))
        assertNull(Pattern.parse("ud"))
    }

    @Test fun `sound modes cycle`() {
        assertEquals(SoundMode.VIBRATE, nextSoundMode(SoundMode.RING, true))
        assertEquals(SoundMode.SILENT, nextSoundMode(SoundMode.VIBRATE, true))
        assertEquals(SoundMode.RING, nextSoundMode(SoundMode.SILENT, true))
        assertEquals("no access, no silent", SoundMode.RING, nextSoundMode(SoundMode.VIBRATE, false))
    }

    @Test fun `every action survives saving`() {
        val actions = listOf(
            Action.OpenApp("com.example.app", "Tab\there, slash \\t and\nline \\"),
            Action.CycleSound, Action.Flashlight, Action.PlayPause, Action.NextTrack, Action.Screenshot,
            Action.LockScreen, Action.BatterySaverSettings,
        ) + SoundMode.entries.map { Action.SetSound(it) }
        val list = actions.mapIndexed { i, a -> Preset("p$i", Pattern.parse("UDDU")!!, a, i % 2 == 0) }
        assertEquals(list, PresetCodec.decode(PresetCodec.encode(list)))
    }

    @Test fun `no presets survive saving`() =
        assertEquals(emptyList<Preset>(), PresetCodec.decode(PresetCodec.encode(emptyList())))

    @Test fun `damaged lines are skipped`() {
        val good = PresetCodec.encode(listOf(uud))
        val bad = listOf("", "x", "a\t1\tUX\tlock", "a\t1\tU\tlock", "a\t1\t@1WAVE\tlock", "a\t1\t~1300,1,2\tlock", "a\t1\t~1\tlock", "a\t1\tUU\tunknown", "a\t1\tUU\topen_app\tpkg",
            "a\t1\tUU\tsound_set\tLOUD", "\t1\tUU\tlock")
        assertEquals(listOf(uud), PresetCodec.decode((bad + good).joinToString("\n")))
    }

    @Test fun `all glyphs have the same size`() {
        for (c in ' '..'Z') {
            val g = DotFont.glyph(c)
            assertEquals("$c", DotFont.HEIGHT, g.size)
            assertTrue("$c", g.all { it.length == DotFont.ADVANCE - 1 })
        }
        for (a in listOf(DotFont.arrowUp, DotFont.arrowDown)) {
            assertNotNull(a.singleOrNull { it == "#######" })
            assertEquals(DotFont.HEIGHT, a.size)
        }
    }

    @Test fun `the texts of the app have glyphs`() {
        val labels = PresetRules.defaults.map { it.action.label } + SoundMode.entries.map { Action.SetSound(it).label } +
            listOf(Action.LockScreen.label, Action.BatterySaverSettings.label, "Gesture Blast", "No match")
        for (l in labels) assertTrue(l, l.all(DotFont::covers))
    }
}

class DotIconsTest {
    @org.junit.Test fun `every icon is a full square of known marks`() {
        for (icon in DotIcons.all) {
            org.junit.Assert.assertEquals(DotIcons.SIZE, icon.size)
            org.junit.Assert.assertTrue(icon.toString(), icon.all { row -> row.length == DotIcons.SIZE && row.all { it in ".#o" } })
        }
    }
}
