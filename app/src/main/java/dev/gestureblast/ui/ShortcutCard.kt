package dev.gestureblast.ui

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.view.View

/** How to free the two-key press from Android's own shortcut, or null if it is free. */
fun Activity.shortcutCard(status: ServiceStatus): View? {
    val users = status.shortcutUsers
    if (users.isEmpty()) return null
    return card(this).apply {
        addView(text(context, "Android's volume key shortcut blocks the widget", 17f, Palette.RED))
        stack(text(context, "It is set to ${users.joinToString(" and ")}. While it is on, Android keeps every press of both volume keys " +
            "to itself. In the accessibility settings, open that entry, tap its shortcut, and turn off the volume keys.",
            14f, Palette.GREY), 6)
        stack(button(context, "Accessibility settings", strong = true) {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
    }
}
