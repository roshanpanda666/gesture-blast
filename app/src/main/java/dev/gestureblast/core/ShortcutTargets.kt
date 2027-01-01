package dev.gestureblast.core

/**
 * What Android's volume key shortcut (holding both keys) starts, from its setting: component names
 * separated by colons. While there is any, Android keeps every press of both keys to itself, short
 * ones too, and no accessibility service hears of it. The widget cannot open then.
 */
object ShortcutTargets {
    fun packages(setting: String?): List<String> =
        setting.orEmpty().split(":").map { it.substringBefore("/").trim() }
            .filter { it.isNotEmpty() && it != "null" }.distinct()
}
