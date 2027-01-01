package dev.gestureblast.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import dev.gestureblast.core.ShortcutTargets

/** What the accessibility settings say about this app and its neighbours. */
class ServiceStatus(private val context: Context) {
    private val enabled: List<AccessibilityServiceInfo> = context.getSystemService(AccessibilityManager::class.java)
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)

    val isOn = enabled.any { it.resolveInfo.serviceInfo.packageName == context.packageName }

    /** Other services that may take volume keys, such as Eye control. */
    val otherKeyFilters: List<String> = enabled
        .filter { it.resolveInfo.serviceInfo.packageName != context.packageName }
        .filter { it.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_FILTER_KEY_EVENTS != 0 }
        .map { it.resolveInfo.loadLabel(context.packageManager).toString() }

    /** What holding both volume keys starts. Anything here stops the widget: see [ShortcutTargets]. */
    val shortcutUsers: List<String> = ShortcutTargets.packages(
        runCatching { Settings.Secure.getString(context.contentResolver, "accessibility_shortcut_target_service") }.getOrNull(),
    ).map(::appName)

    private fun appName(packageName: String) = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault("an accessibility feature")
}
