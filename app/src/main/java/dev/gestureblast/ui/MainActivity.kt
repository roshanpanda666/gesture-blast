package dev.gestureblast.ui

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Switch
import dev.gestureblast.PresetStore
import dev.gestureblast.core.Preset

class MainActivity : PageActivity("Gesture Blast") {
    private val store by lazy { PresetStore(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && !store.onboarded) open(OnboardingActivity::class.java)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun open(screen: Class<*>) = startActivity(Intent(this, screen))

    override fun build(page: LinearLayout) {
        val status = ServiceStatus(this)
        page.stack(card(this).apply {
            val line = row(context)
            line.beside(text(context, "●", 14f, if (status.isOn) Palette.WHITE else Palette.RED).apply {
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            line.beside(text(context, if (status.isOn) "Ready" else "The service is off", 17f), 1f, 10)
            addView(line)
            stack(text(context, if (status.isOn) "Press both volume keys together, twice, in any app. Then enter a pattern."
                else "Turn on the accessibility service to use the volume keys.", color = Palette.GREY), 6)
            if (!status.isOn) stack(button(context, "Set up", strong = true) { open(OnboardingActivity::class.java) })
        }, 20)
        for (name in status.otherKeyFilters) {
            page.stack(card(this).apply {
                addView(text(context, "$name can use the volume keys too", 15f, Palette.RED))
                stack(text(context, "Both apps get every press. Turn off volume keys there, or turn that service off, while you use Gesture Blast.",
                    14f, Palette.GREY), 6)
            })
        }

        page.stack(DotTextView(this, "Presets", 2f).apply { isAccessibilityHeading = true }, 28)
        val presets = store.presets
        if (presets.isEmpty()) page.stack(text(this, "No presets yet. Add one to get started.", color = Palette.GREY))
        for (p in presets) page.stack(presetCard(p))
        page.stack(button(this, "Add preset", strong = true) { open(EditPresetActivity::class.java) }, 16)

        val links = row(this)
        links.beside(button(this, "Practice") { open(PracticeActivity::class.java) }, 1f)
        links.beside(button(this, "Setup and help") { open(OnboardingActivity::class.java) }, 1f, 12)
        page.stack(links, 12)
    }

    private fun presetCard(p: Preset) = row(this).apply {
        background = box(context, Palette.CARD, 18)
        setPadding(dp(16), dp(14), dp(12), dp(14))
        val info = column(context)
        info.addView(text(context, p.action.label, 16f, if (p.enabled) Palette.WHITE else Palette.GREY))
        info.stack(PatternView(context, 2f).apply {
            pattern = p.pattern
            alpha = if (p.enabled) 1f else 0.4f
        }, 10)
        beside(info, 1f)
        beside(Switch(context).apply {
            isChecked = p.enabled
            contentDescription = "Enable ${p.action.label}"
            minHeight = dp(48)
            setOnCheckedChangeListener { _, on ->
                store.save(p.copy(enabled = on))
                // After the switch has handled the tap; this replaces it.
                post { refresh() }
            }
        }, startDp = 12)
        isClickable = true
        setOnClickListener {
            startActivity(Intent(context, EditPresetActivity::class.java).putExtra(EditPresetActivity.EXTRA_ID, p.id))
        }
    }
}
