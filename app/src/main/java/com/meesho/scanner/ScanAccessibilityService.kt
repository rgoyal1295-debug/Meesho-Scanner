package com.meesho.scanner

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Finds visible editable fields in Chrome and sets their text.
 * It only performs ACTION_SET_TEXT. It never clicks, so forms are never submitted.
 */
class ScanAccessibilityService : AccessibilityService() {

    enum class Result { OK, NO_PAGE, NO_FIELD, FAILED }

    companion object {
        @Volatile var instance: ScanAccessibilityService? = null
        private val BROWSERS = setOf(
            "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary"
        )
    }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: android.content.Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun browserRoots(): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        try {
            for (w in windows) {
                val r = w.root ?: continue
                if (r.packageName?.toString() in BROWSERS) out.add(r)
            }
        } catch (_: Exception) {}
        if (out.isEmpty()) {
            rootInActiveWindow?.takeIf { it.packageName?.toString() in BROWSERS }?.let { out.add(it) }
        }
        return out
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, depth: Int = 0) {
        if (node == null || depth > 80) return
        if (node.isEditable && node.isVisibleToUser && !isBrowserChrome(node)) out.add(node)
        for (i in 0 until node.childCount) collect(node.getChild(i), out, depth + 1)
    }

    /** Excludes Chrome's own address bar / search box. */
    private fun isBrowserChrome(n: AccessibilityNodeInfo): Boolean {
        val id = n.viewIdResourceName ?: return false
        return id.contains("url_bar") || id.contains("search_box") || id.contains("omnibox")
    }

    private fun fields(): List<AccessibilityNodeInfo>? {
        val roots = browserRoots()
        if (roots.isEmpty()) return null
        val list = mutableListOf<AccessibilityNodeInfo>()
        roots.forEach { collect(it, list) }
        val r = android.graphics.Rect()
        val keyed = list.map { n -> n.getBoundsInScreen(r); Triple(n, r.top, r.left) }
        return keyed.sortedWith(compareBy({ it.second }, { it.third })).map { it.first }
    }

    /** Sets text of the [position]-th (0-based) editable field on the page. */
    fun setField(position: Int, text: String): Result {
        val list = fields() ?: return Result.NO_PAGE
        val node = list.getOrNull(position) ?: return Result.NO_FIELD
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) Result.OK else Result.FAILED
    }
}
