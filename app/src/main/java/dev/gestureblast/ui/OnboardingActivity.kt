package dev.gestureblast.ui

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.Toast
import dev.gestureblast.PresetStore

class OnboardingActivity : PageActivity("Setup") {
    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun build(page: LinearLayout) {
        val service = ServiceStatus(this).isOn
        val silent = getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

        page.stack(text(this, "Press both volume keys together, twice. A small widget opens over any app. Enter a pattern with " +
            "volume up and down, and its action runs.", color = Palette.GREY), 20)

        step(page, "1", "Accessibility service", if (service) "On" else "Needed") {
            stack(text(context, "Android gives the volume keys only to an accessibility service. This one receives key presses and " +
                "uses only the two volume keys. It cannot read your screen, and the app has no internet access.", 14f, Palette.GREY), 8)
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
        step(page, "2", "Do Not Disturb access", if (silent) "Allowed" else "Optional") {
            stack(text(context, "Only for the Silent sound mode, which Android ties to Do Not Disturb. Without it, " +
                "Next sound mode switches between ring and vibrate.", 14f, Palette.GREY), 8)
            stack(button(context, "Do Not Disturb settings") { go(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) })
        }
        step(page, "3", "Try it", null) {
            stack(text(context, "The practice screen shows what it sees and runs nothing.", 14f, Palette.GREY), 8)
            stack(button(context, "Practice") { startActivity(Intent(context, PracticeActivity::class.java)) })
        }
        step(page, "!", "Good to know", null) {
            val facts = listOf(
                "Battery saver: Android does not let an ordinary app switch it. The action opens its settings screen, and you tap the switch.",
                "Holding both volume keys is still Android's accessibility shortcut. Use short presses for Gesture Blast.",
                "The widget also works on the lock screen, for anyone who holds the phone. An app opened there normally stays behind the lock until you unlock.",
                "In an app that uses the volume keys itself, such as a camera, the presses that open the widget reach that app too.",
            )
            for (f in facts) stack(text(context, f, 14f, Palette.GREY), 8)
        }
        page.stack(button(this, "Done", strong = service) { finish() }, 24)
    }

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

    private fun go(intent: Intent) {
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "Could not open this settings screen", Toast.LENGTH_SHORT).show() }
    }
}
