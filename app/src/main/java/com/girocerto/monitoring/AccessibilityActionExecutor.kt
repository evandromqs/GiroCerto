package com.girocerto.monitoring

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/** Owns all automated taps; detection and offer analysis never click UI nodes. */
internal class AccessibilityActionExecutor(
    private val service: AccessibilityService,
    private val windowOwners: WindowOwnerHints,
    private val targetPackages: Set<String>
) {
    fun accept(targetPackage: String): Boolean =
        clickInOfferApp(targetPackage) { OfferActionLabels.isAccept(it.label, it.viewId) }

    fun reject(targetPackage: String): Boolean =
        clickInOfferApp(targetPackage) { OfferActionLabels.isReject(it.label, it.viewId) }

    /** Taps only inside windows owned by the app that showed the offer. */
    private fun clickInOfferApp(targetPackage: String, matches: (Candidate) -> Boolean): Boolean {
        if (targetPackage.isBlank() || targetPackage !in targetPackages) return false
        visibleWindows().forEach { window ->
            val root = window.root ?: return@forEach
            try {
                val owner = windowOwners.owner(window.id, root.packageName?.toString(), SystemClock.elapsedRealtime())
                if ((owner == targetPackage || root.packageName?.toString() == targetPackage) && findAndClick(root, matches)) return true
            } finally { recycle(root) }
        }
        activeRoot()?.let { root ->
            try { if (root.packageName?.toString() == targetPackage && findAndClick(root, matches)) return true }
            finally { recycle(root) }
        }
        return false
    }

    fun disconnect(targetPackage: String = ""): Boolean {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        activeRoot()?.let(roots::add)
        try {
            visibleWindows().forEach { window ->
                val root = window.root ?: return@forEach
                val pkg = root.packageName?.toString().orEmpty()
                if (targetPackage.isBlank() || pkg == targetPackage) roots += root else recycle(root)
            }
            roots.forEach { root ->
                if (findAndClick(root) { node ->
                        node.label?.let(DISCONNECT_TEXT::matches) == true || DISCONNECT_IDS.any(node.viewId::contains)
                    }) return true
            }
        } finally { roots.forEach(::recycle) }
        return false
    }

    private class Candidate(val label: String?, val viewId: String)

    private fun findAndClick(node: AccessibilityNodeInfo, matches: (Candidate) -> Boolean): Boolean {
        val viewId = node.viewIdResourceName?.lowercase().orEmpty()
        val labels = listOfNotNull(node.text?.toString(), node.contentDescription?.toString()).ifEmpty { listOf(null) }
        if (labels.any { matches(Candidate(it?.trim(), viewId)) }) {
            var target: AccessibilityNodeInfo? = node
            while (target != null && !target.isClickable) target = target.parent
            if (target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
            if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            val bounds = Rect().also(node::getBoundsInScreen)
            if (bounds.width() > 0 && bounds.height() > 0 && tap(bounds.centerX().toFloat(), bounds.centerY().toFloat())) return true
        }
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            try { if (findAndClick(child, matches)) return true }
            finally { recycle(child) }
        }
        return false
    }

    private fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 80)
        return service.dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun activeRoot() = service.rootInActiveWindow
    private fun visibleWindows() = try { service.windows.sortedByDescending { it.layer } } catch (_: Exception) { emptyList() }

    private companion object {
        val DISCONNECT_TEXT = Regex("(?i)^(ficar offline|desconectar|parar de receber( corridas| ofertas)?|go offline|stop requests)$")
        val DISCONNECT_IDS = setOf("go_offline", "offline_button")

        fun recycle(node: AccessibilityNodeInfo) {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }
}
