package dev.gestureblast.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.view.accessibility.AccessibilityManager

/** What the accessibility settings say about this app and its neighbours. */
class ServiceStatus(context: Context) {
    private val enabled: List<AccessibilityServiceInfo> = context.getSystemService(AccessibilityManager::class.java)
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)

    val isOn = enabled.any { it.resolveInfo.serviceInfo.packageName == context.packageName }

    /** Other services that may take volume keys, such as Eye control. */
    val otherKeyFilters: List<String> = enabled
        .filter { it.resolveInfo.serviceInfo.packageName != context.packageName }
        .filter { it.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_FILTER_KEY_EVENTS != 0 }
        .map { it.resolveInfo.loadLabel(context.packageManager).toString() }
}
