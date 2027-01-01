package dev.gestureblast.ui

import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.View
import android.widget.LinearLayout
import dev.gestureblast.HistoryStore
import dev.gestureblast.PresetStore
import dev.gestureblast.core.DotIcons
import dev.gestureblast.core.HistoryCodec
import dev.gestureblast.core.HistoryEntry
import dev.gestureblast.core.HistoryEntry.Outcome
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/** What ran, when, and by which gesture; to find the one that runs by accident. */
class HistoryActivity : PageActivity("History") {
    private val history by lazy { HistoryStore(this) }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun buildTop(top: LinearLayout) {
        if (history.entries.isNotEmpty()) top.beside(iconButton(this, DotIcons.delete, "Clear the history", ::confirmClear), startDp = 8)
    }

    override fun build(page: LinearLayout) {
        val entries = history.entries
        page.stack(text(this, if (entries.isEmpty()) "Nothing has run yet. Each gesture that starts something appears here."
            else "The last ${HistoryCodec.SIZE} at most, only on this phone. Touch one to change its gesture.", 14f, Palette.GREY), 12)
        val known = PresetStore(this).presets.map { it.id }.toSet()
        for ((day, those) in entries.groupBy { dayOf(it.timeMs) }) {
            page.section(day)
            page.stack(column(this).apply {
                background = box(context, Palette.CARD, 24)
                clipToOutline = true
                for (e in those) addView(entry(e, e.preset.id in known))
            })
        }
    }

    private fun dayOf(t: Long): String {
        val day = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()
        return when (day) {
            LocalDate.now() -> "Today"
            LocalDate.now().minusDays(1) -> "Yesterday"
            // As 2027-01-31: the dot font has digits and Latin letters only.
            else -> day.toString()
        }
    }

    private fun entry(e: HistoryEntry, exists: Boolean): View = row(this).apply {
        setPadding(dp(14), dp(13), dp(16), dp(13))
        beside(spot(context, DotIcons.of(e.preset.action), e.outcome == Outcome.RAN))
        beside(column(context).apply {
            addView(text(context, e.preset.action.label, 16f).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            stack(triggerView(context, e.preset.trigger, 1.6f), 7)
        }, 1f, 14)
        beside(column(context).apply {
            addView(text(context, DateFormat.getTimeFormat(context).format(Date(e.timeMs)), 13f, Palette.GREY))
            when (e.outcome) {
                Outcome.RAN -> {}
                Outcome.STOPPED -> addView(text(context, "Stopped", 13f, Palette.WHITE))
                Outcome.FAILED -> addView(text(context, "Failed", 13f, Palette.RED))
            }
        }, startDp = 10)
        if (exists) {
            background = RippleDrawable(ColorStateList.valueOf(Palette.DIM), null, box(context, Palette.WHITE, 0))
            setOnClickListener {
                startActivity(Intent(context, EditPresetActivity::class.java).putExtra(EditPresetActivity.EXTRA_ID, e.preset.id))
            }
        }
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setMessage("Clear the history?")
            .setPositiveButton("Clear") { _, _ ->
                history.clear()
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
