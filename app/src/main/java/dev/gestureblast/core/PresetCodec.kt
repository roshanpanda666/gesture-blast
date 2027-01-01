package dev.gestureblast.core

/** Presets as text: one line each, with tab-separated fields. */
object PresetCodec {
    fun encode(presets: List<Preset>): String = presets.joinToString("\n") { p ->
        val fields = listOf(p.id, flag(p.enabled) + flag(p.whenLocked), encodeTrigger(p.trigger)) + encodeAction(p.action)
        fields.joinToString("\t", transform = ::escape)
    }

    /** Lines that cannot be read are skipped, so one damaged preset does not cost the others. */
    fun decode(text: String): List<Preset> = text.split("\n").mapNotNull(::decodeLine)

    /** A pattern is its letters, as in version 1.0. Motions start with a sign that no pattern has. */
    private fun encodeTrigger(t: Trigger): String = when (t) {
        is Trigger.Volume -> t.pattern.toString()
        is Trigger.Motion -> "@${flag(t.anyTime)}${t.motion.name}"
        is Trigger.Taps -> "#${flag(t.anyTime)}${t.pattern}"
        is Trigger.Recorded -> "~${flag(t.anyTime)}" + t.template.takes.joinToString(";") { take ->
            (listOf(take.durationMs) + take.values).joinToString(",")
        }
    }

    private fun flag(on: Boolean) = if (on) "1" else "0"

    private fun decodeTrigger(s: String): Trigger? {
        val anyTime = s.getOrNull(1) == '1'
        return when (s.firstOrNull()) {
            '@' -> BuiltInMotion.entries.find { it.name == s.drop(2) }?.let { Trigger.Motion(it, anyTime) }
            '#' -> TapPattern.parse(s.drop(2))?.let { Trigger.Taps(it, anyTime) }
            '~' -> {
                val takes = s.drop(2).split(";").map { take ->
                    val n = take.split(",").map { it.toIntOrNull() ?: return null }
                    if (n.size != 1 + MotionTake.POINTS * MotionTake.CHANNELS || n[0] <= 0) return null
                    MotionTake(n[0], n.drop(1))
                }
                Trigger.Recorded(MotionTemplate(takes), anyTime)
            }
            else -> Pattern.parse(s)?.takeIf { it.size in PresetRules.MIN_STEPS..PresetRules.MAX_STEPS }?.let(Trigger::Volume)
        }
    }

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
        is Action.Rose -> listOf("rose", a.macro, a.title, flag(a.asks)) + a.args.flatMap { listOf(it.key, it.value) }
    }

    private fun decodeLine(line: String): Preset? {
        val f = line.split("\t").map(::unescape)
        if (f.size < 4 || f[0].isEmpty()) return null
        val trigger = decodeTrigger(f[2]) ?: return null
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
            "rose" -> {
                if (f.size < 7 || f.size % 2 == 0 || f[4].isEmpty()) return null
                // Anything unclear asks: better one question too many than a message too many.
                Action.Rose(f[4], f[5], f[6] != "0", f.drop(7).chunked(2).associate { it[0] to it[1] })
            }
            else -> return null
        }
        // Up to version 1.8 there was no second flag.
        val whenLocked = f[1].getOrNull(1)?.let { it == '1' } ?: !action.asks
        return Preset(f[0], trigger, action, f[1].startsWith("1"), whenLocked)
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
