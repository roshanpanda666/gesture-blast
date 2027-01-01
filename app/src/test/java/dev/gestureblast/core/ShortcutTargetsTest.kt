package dev.gestureblast.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ShortcutTargetsTest {
    @Test fun `no shortcut`() {
        for (s in listOf(null, "", "null", ":")) assertEquals("$s", emptyList<String>(), ShortcutTargets.packages(s))
    }

    @Test fun `one or more targets`() {
        val blast = "dev.gestureblast/dev.gestureblast.service.BlastService"
        assertEquals(listOf("dev.gestureblast"), ShortcutTargets.packages(blast))
        assertEquals(listOf("dev.gestureblast", "com.android.server.accessibility"), ShortcutTargets.packages(
            "$blast:com.android.server.accessibility/ColorInversion:com.android.server.accessibility/MagnificationController"))
    }
}
