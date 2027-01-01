package dev.gestureblast.ui

import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import dev.gestureblast.PresetStore
import dev.gestureblast.core.BuiltInMotion
import dev.gestureblast.core.DotIcons
import dev.gestureblast.core.MotionClassifier
import dev.gestureblast.core.MotionFeatures
import dev.gestureblast.core.MotionMatcher
import dev.gestureblast.core.MotionProfile
import dev.gestureblast.core.MotionSample
import dev.gestureblast.service.MotionLog
import dev.gestureblast.service.MotionSource
import dev.gestureblast.service.VolumeEvent

/** Learns how this user shakes, chops and twists: each one three times. */
class TeachActivity : KeyPageActivity("Teach") {
    private val motion by lazy { MotionSource(this, ::onMotion) }
    private val matcher = MotionMatcher(MotionClassifier())
    private val takes = mutableMapOf<BuiltInMotion, List<MotionFeatures>>()
    private var at = 0
    private var result: String? = null
    private lateinit var status: TextView

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        refresh()
        if (result == null) motion.start()
    }

    override fun onPause() {
        motion.stop()
        matcher.reset()
        super.onPause()
    }

    override fun onVolume(e: VolumeEvent) {}

    override fun build(page: LinearLayout) {
        val done = result
        if (done != null) {
            page.stack(text(this, done, 17f), 28)
            return
        }
        val m = BuiltInMotion.entries[at]
        page.stack(text(this, "${at + 1} of ${BuiltInMotion.entries.size}", color = Palette.GREY), 20)
        page.stack(column(this).apply {
            background = box(context, Palette.CARD, 28)
            clipToOutline = true
            addView(DotField(context, 170, DotIcons.of(m)))
        }, 12)
        page.stack(DotTextView(this, m.label, 3f), 24)
        page.stack(text(this, m.how, 17f), 16)
        page.stack(text(this, "Hold still for a moment before and after each one. Do it the way you will use it.", color = Palette.GREY), 8)
        status = text(this, "", 20f).apply {
            gravity = Gravity.CENTER
            minLines = 2
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        page.stack(status, 32)
        show()
    }

    override fun buildBar(bar: LinearLayout) {
        bar.stack(row(this).apply {
            beside(button(context, if (result == null) "Start over" else "Teach again") { restart() }, 1f)
            if (result != null) beside(button(context, "Done", strong = true) { finish() }, 1f, 10)
        }, 8)
    }

    private fun restart() {
        takes.clear()
        at = 0
        result = null
        matcher.reset()
        motion.start()
        refresh()
    }

    private fun show(problem: String? = null) {
        val n = takes[BuiltInMotion.entries[at]].orEmpty().size
        status.text = problem ?: if (n == 0) "Now: do it" else "$n of ${MotionProfile.TAKES}. Again."
        status.setTextColor(if (problem == null) Palette.WHITE else Palette.RED)
    }

    private fun onMotion(s: MotionSample) {
        val seen = matcher.onSample(s, emptyList()) ?: return
        val f = seen.features
        val m = BuiltInMotion.entries[at]
        MotionLog.add(m.name, seen)
        // Once is not twice, and a weak example would make the app react to anything.
        if (maxOf(f.turns, f.swings) < 3 || (f.peakAcc < 8f && f.peakGyro < 4f)) {
            status.performHapticFeedback(HapticFeedbackConstants.REJECT)
            show("That was too little. Do it twice in one go.")
            return
        }
        status.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        val list = takes[m].orEmpty() + f
        takes[m] = list
        if (list.size < MotionProfile.TAKES) return show()
        if (at < BuiltInMotion.entries.size - 1) at++ else finishTeaching()
        refresh()
    }

    private fun finishTeaching() {
        motion.stop()
        val profile = MotionProfile(takes.toMap())
        val mixed = profile.confused()
        result = if (mixed == null) {
            PresetStore(this).profile = profile
            "Learned. Try them on the practice screen."
        } else {
            "Your “${mixed.first.label}” and “${mixed.second.label}” are too much alike, so nothing was saved. " +
                "Make the shake short and fast, the chop wide and slower, and the twist only with your wrist."
        }
    }
}
