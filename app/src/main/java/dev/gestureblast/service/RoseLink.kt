package dev.gestureblast.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import dev.gestureblast.core.Action

/**
 * Runs macros through the Rose Voice app on the same phone. That app talks to Rose, so this one still
 * needs no internet permission. Rose Voice decides whom it listens to, by signature.
 */
class RoseLink(private val context: Context, private val tell: (String) -> Unit) {
    /** Null if it was handed over, otherwise why not. */
    fun run(a: Action.Rose): String? {
        if (!installed(context)) return "Rose Voice is not installed"
        if (!allowed(context)) return NOT_ALLOWED
        val job = Job(a)
        val intent = Intent().setComponent(ComponentName(PACKAGE, "$PACKAGE.MacroService"))
        val bound = runCatching { context.bindService(intent, job, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        // Even a failed try has to be unbound.
        if (!bound) job.close()
        return if (bound) null else "Could not reach Rose Voice"
    }

    /** One macro, from the connection to its answer. */
    private inner class Job(private val action: Action.Rose) : ServiceConnection {
        private val main = Handler(Looper.getMainLooper())
        private var sent = false
        private val giveUp = Runnable(::close)

        private val answers = Messenger(Handler(Looper.getMainLooper()) { m ->
            m.data.getString("text")?.let(tell)
            if (m.data.getString("state") in listOf("done", "failed")) close()
            true
        })

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            // Android may connect again after Rose Voice restarted; the macro must not run twice.
            if (sent) return
            sent = true
            val m = Message.obtain(null, RUN).apply {
                replyTo = answers
                data = Bundle().apply {
                    putString("macro", action.macro)
                    putBundle("args", Bundle().apply { action.args.forEach(::putString) })
                }
            }
            try {
                Messenger(binder).send(m)
                main.postDelayed(giveUp, GIVE_UP_MS)
            } catch (_: RemoteException) {
                tell("Could not reach Rose Voice")
                close()
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            tell("Rose Voice stopped. Check whether “${action.title}” was done.")
            close()
        }

        fun close() {
            main.removeCallbacks(giveUp)
            runCatching { context.unbindService(this) }
        }
    }

    companion object {
        const val PACKAGE = "dev.rose.voice"
        private const val PERMISSION = "$PACKAGE.permission.RUN_MACRO"
        private const val RUN = 1
        private const val GIVE_UP_MS = 12 * 60_000L
        const val NOT_ALLOWED = "Rose Voice does not accept this app yet. Update Rose Voice, then install Gesture Blast again."

        fun installed(context: Context) = runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

        fun allowed(context: Context) = context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

        /** Rose Voice's screen for choosing a macro; read its answer with [chosen]. */
        fun picker() = Intent().setComponent(ComponentName(PACKAGE, "$PACKAGE.MacroPickActivity"))

        fun chosen(data: Intent): Action.Rose? {
            val macro = data.getStringExtra("macro") ?: return null
            val args = data.getBundleExtra("args") ?: Bundle()
            return Action.Rose(macro, data.getStringExtra("title") ?: macro, data.getBooleanExtra("asks", true),
                args.keySet().sorted().mapNotNull { k -> args.getString(k)?.let { k to it } }.toMap())
        }
    }
}
