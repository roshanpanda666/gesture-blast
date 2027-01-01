package dev.gestureblast.core

/** Presets as text: one line each, with tab-separated fields. */
object PresetCodec {
    fun encode(presets: List<Preset>): String = presets.joinToString("\n") { p ->
        val fields = listOf(p.id, if (p.enabled) "1" else "0", p.pattern.toString()) + encodeAction(p.action)
        fields.joinToString("\t", transform = ::escape)
    }

    /** Lines that cannot be read are skipped, so one damaged preset does not cost the others. */
    fun decode(text: String): List<Preset> = text.split("\n").mapNotNull(::decodeLine)

    private fun encodeAction(a: Action): List<String> = when (a) {
        is Action.OpenApp -> listOf("open_app", a.packageName, a.appName)
        Action.CycleSound -> listOf("sound_cycle")
        is Action.SetSound -> listOf("sound_set", a.mode.name)
        Action.Flashlight -> listOf("flashlight")
        Action.PlayPause -> listOf("play_pause")
        Action.NextTrack -> listOf("next_track")
        Action.Screenshot -> listOf("screenshot")
        Action.LockScreen -> listOf("lock")
        Action.BatterySaverSettings -> listOf("battery_saver")
    }

    private fun decodeLine(line: String): Preset? {
        val f = line.split("\t").map(::unescape)
        if (f.size < 4 || f[0].isEmpty()) return null
        val pattern = Pattern.parse(f[2])?.takeIf { it.size in PresetRules.MIN_STEPS..PresetRules.MAX_STEPS }
            ?: return null
        val action = when (f[3]) {
            "open_app" -> Action.OpenApp(f.getOrNull(4) ?: return null, f.getOrNull(5) ?: return null)
            "sound_cycle" -> Action.CycleSound
            "sound_set" -> Action.SetSound(SoundMode.entries.find { it.name == f.getOrNull(4) } ?: return null)
            "flashlight" -> Action.Flashlight
            "play_pause" -> Action.PlayPause
            "next_track" -> Action.NextTrack
            "screenshot" -> Action.Screenshot
            "lock" -> Action.LockScreen
            "battery_saver" -> Action.BatterySaverSettings
            else -> return null
        }
        return Preset(f[0], pattern, action, f[1] == "1")
    }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")

    private fun unescape(s: String) = buildString {
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c != '\\' || i == s.length) { append(c); continue }
            when (val e = s[i++]) {
                't' -> append('\t')
                'n' -> append('\n')
                else -> append(e)
            }
        }
    }
}
