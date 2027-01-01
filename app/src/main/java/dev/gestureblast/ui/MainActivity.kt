package dev.gestureblast.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.View
import android.widget.LinearLayout
import dev.gestureblast.PresetStore
import dev.gestureblast.core.DotIcons
import dev.gestureblast.core.Preset
import dev.gestureblast.core.Trigger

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

    override fun buildTop(top: LinearLayout) {
        top.beside(iconButton(this, DotIcons.history, "History") { open(HistoryActivity::class.java) }, startDp = 8)
        top.beside(iconButton(this, DotIcons.help, "Setup and help") { open(OnboardingActivity::class.java) }, startDp = 8)
    }

    override fun build(page: LinearLayout) {
        val status = ServiceStatus(this)
        val blocked = shortcutCard(status)
        val ready = status.isOn && blocked == null
        val paused = ready && store.paused
        page.stack(column(this).apply {
            background = box(context, Palette.CARD, 28)
            clipToOutline = true
            addView(DotField(context, 132, DotIcons.volume).apply { lively = ready && !paused })
            addView(column(context).apply {
                setPadding(dp(20), dp(2), dp(20), dp(20))
                val line = row(context)
                line.beside(text(context, "●", 12f, if (paused) Palette.GREY else if (ready) Palette.WHITE else Palette.RED).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
                line.beside(text(context, if (paused) "Paused" else if (ready) "Ready" else if (status.isOn) "Not ready" else "The service is off", 18f), 1f, 8)
                if (ready) line.beside(toggle(context, !paused, "All gestures") { on ->
                    store.paused = !on
                    refreshSoon()
                }, startDp = 12)
                addView(line)
                stack(text(context, if (paused) "No gesture works until you switch them on again, here or in Quick Settings."
                    else if (ready) "Both volume keys together, twice. Then a pattern, a motion or taps on the back."
                    else if (status.isOn) "The service is on, but one setting is in the way."
                    else "Turn on the accessibility service to use your gestures.", 14f, Palette.GREY), 4)
                if (!status.isOn) stack(button(context, "Set up", strong = true) { open(OnboardingActivity::class.java) }, 14)
            })
        }, 16)
        blocked?.let { page.stack(it) }
        for (name in status.otherKeyFilters) {
            page.stack(card(this).apply {
                addView(text(context, "$name can use the volume keys too", 15f, Palette.RED))
                stack(text(context, "Both apps get every press. Turn off volume keys there, or turn that service off, while you use Gesture Blast.",
                    14f, Palette.GREY), 6)
            })
        }

        val presets = store.presets
        if (presets.isEmpty()) page.stack(text(this, "No gestures yet. Add one to get started.", color = Palette.GREY), 28)
        group(page, "Volume keys", presets.filter { it.trigger is Trigger.Volume })
        group(page, "Motion", presets.filter { it.trigger is Trigger.Motion || it.trigger is Trigger.Recorded })
        group(page, "Back taps", presets.filter { it.trigger is Trigger.Taps })
    }

    override fun buildBar(bar: LinearLayout) {
        bar.stack(row(this).apply {
            beside(button(context, "Practice") { open(PracticeActivity::class.java) }, 2f)
            beside(button(context, "+ New gesture", strong = true) { open(EditPresetActivity::class.java) }, 3f, 10)
        }, 8)
    }

    /** After a switch has finished moving; this replaces it. */
    private fun refreshSoon() {
        window.decorView.postDelayed({ if (!isDestroyed) refresh() }, 250)
    }

    private fun group(page: LinearLayout, name: String, presets: List<Preset>) {
        if (presets.isEmpty()) return
        page.section(name)
        page.stack(presetList(this, presets) { p ->
            toggle(this, p.enabled, "Enable ${p.action.label}") { on ->
                store.save(p.copy(enabled = on))
                refreshSoon()
            }
        }.apply {
            presets.forEachIndexed { i, p ->
                getChildAt(i).setOnClickListener {
                    startActivity(Intent(context, EditPresetActivity::class.java).putExtra(EditPresetActivity.EXTRA_ID, p.id))
                }
            }
        })
    }
}

/** Presets as rows of one card: what runs, and how. [end] makes what goes at the end of a row. */
fun presetList(c: Context, presets: List<Preset>, end: (Preset) -> View?) = column(c).apply {
    background = box(c, Palette.CARD, 24)
    clipToOutline = true
    for (p in presets) addView(row(c).apply {
        setPadding(c.dp(14), c.dp(13), c.dp(14), c.dp(13))
        background = RippleDrawable(ColorStateList.valueOf(Palette.DIM), null, box(c, Palette.WHITE, 0))
        beside(spot(c, DotIcons.of(p.action), p.enabled))
        beside(column(c).apply {
            addView(text(c, p.action.label, 16f, if (p.enabled) Palette.WHITE else Palette.GREY).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            stack(row(c).apply {
                beside(triggerView(c, p.trigger, 1.6f).apply { alpha = if (p.enabled) 1f else 0.4f })
                if ((p.trigger as? Trigger.Moving)?.anyTime == false) beside(chip(c, "widget only"), startDp = 10)
            }, 7)
        }, 1f, 14)
        end(p)?.let { beside(it, startDp = 10) }
    })
}
