package dev.gestureblast.ui

import android.annotation.TargetApi
import android.app.NotificationManager
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.Toast
import dev.gestureblast.PresetStore
import dev.gestureblast.R
import dev.gestureblast.service.PauseTile

class OnboardingActivity : PageActivity("Setup") {
    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun build(page: LinearLayout) {
        val status = ServiceStatus(this)
        val service = status.isOn
        val silent = getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

        page.stack(text(this, "Press both volume keys together, twice. A tiny widget opens next to the front camera, over any app. Enter a pattern with volume up and " +
            "down, shake or turn the phone, or tap a rhythm on its back, and its action runs. Motions and taps can also work any time the screen is on.", color = Palette.GREY), 20)

        step(page, "1", "Accessibility service", if (service) "On" else "Needed") {
            stack(text(context, "Android gives the volume keys only to an accessibility service. This one receives key presses and " +
                "uses only the two volume keys. Leave its shortcut switch off: it would block the widget. It cannot read your screen, and the app has no internet access.", 14f, Palette.GREY), 8)
            stack(button(context, if (service) "Accessibility settings" else "Turn on the service", strong = !service) {
                go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            })
            if (!service) {
                stack(text(context, "If Android says the setting is restricted: open App info below, tap the menu in the top corner, " +
                    "choose Allow restricted settings, then try again.", 14f, Palette.GREY))
                stack(button(context, "App info") {
                    go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                })
            }
        }
        shortcutCard(status)?.let { page.stack(it, 16) }
        step(page, "2", "Do Not Disturb access", if (silent) "Allowed" else "Optional") {
            stack(text(context, "Only for the Silent sound mode, which Android ties to Do Not Disturb. Without it, " +
                "Next sound mode switches between ring and vibrate.", 14f, Palette.GREY), 8)
            stack(button(context, "Do Not Disturb settings") { go(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) })
        }
        step(page, "3", "Pause switch", "Optional") {
            stack(text(context, "A Quick Settings tile that switches all gestures off and on, for sports or games.", 14f, Palette.GREY), 8)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) stack(button(context, "Add the tile") { addTile() })
            else stack(text(context, "Edit your Quick Settings and add “Gestures”.", 14f, Palette.GREY))
        }
        step(page, "4", "Try it", null) {
            stack(text(context, "The practice screen shows what it sees and runs nothing.", 14f, Palette.GREY), 8)
            stack(button(context, "Practice") { startActivity(Intent(context, PracticeActivity::class.java)) })
        }
        step(page, "!", "Good to know", null) {
            val facts = listOf(
                "Motions and taps that work any time keep the sensors running while the screen is on, which uses some battery. Only what you record or teach the app is kept.",
                "Battery saver: Android does not let an ordinary app switch it. The action opens its settings screen, and you tap the switch.",
                "Android's own volume key shortcut (holding both keys) and this widget cannot be used together. Android gives the keys to only one of them.",
                "The widget also works on the lock screen, for anyone who holds the phone. Each gesture has a switch for that. It starts off for macros that send, call or delete something.",
                "In a pocket, motions and taps are ignored. The practice screen has a switch for that.",
                "In an app that uses the volume keys itself, such as a camera, the presses that open the widget reach that app too.",
            )
            for (f in facts) stack(text(context, f, 14f, Palette.GREY), 8)
        }
    }

    override fun buildBar(bar: LinearLayout) = bar.stack(button(this, "Done", strong = true) { finish() }, 8)

    override fun finish() {
        PresetStore(this).onboarded = true
        super.finish()
    }

    private fun step(page: LinearLayout, mark: String, title: String, state: String?, content: LinearLayout.() -> Unit) {
        page.stack(card(this).apply {
            val head = row(context)
            head.beside(DotTextView(context, mark, 2.4f))
            head.beside(text(context, title, 17f), 1f, 14)
            state?.let { head.beside(text(context, it, 13f, if (it == "Needed") Palette.RED else Palette.GREY), startDp = 8) }
            addView(head)
            content()
        }, 16)
    }

    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private fun addTile() {
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, PauseTile::class.java), getString(R.string.tile_label), Icon.createWithResource(this, R.drawable.ic_tile), mainExecutor,
        ) { if (it == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) Toast.makeText(this, "The tile is already there", Toast.LENGTH_SHORT).show() }
    }

    private fun go(intent: Intent) {
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "Could not open this settings screen", Toast.LENGTH_SHORT).show() }
    }
}
