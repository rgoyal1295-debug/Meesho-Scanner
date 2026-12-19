package com.meesho.scanner

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Finds text input fields in Chrome and sets their text.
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

    private var visited = 0
    private var windowsSeen = 0
    private val classesSeen = linkedSetOf<String>()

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
        windowsSeen = out.size
        return out
    }

    private fun looksLikeInput(n: AccessibilityNodeInfo): Boolean {
        val cls = n.className?.toString() ?: ""
        if (cls.contains("EditText") || cls.contains("AutoComplete")) return true
        if (n.isEditable) return true
        if (n.inputType != 0 && n.isFocusable) return true
        return n.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, depth: Int = 0) {
        if (node == null || depth > 120) return
        visited++
        node.className?.toString()?.let { if (classesSeen.size < 8) classesSeen.add(it.substringAfterLast('.')) }
        if (looksLikeInput(node) && !isBrowserChrome(node)) {
            val r = Rect(); node.getBoundsInScreen(r)
            if (!r.isEmpty) out.add(node)
        }
        for (i in 0 until node.childCount) collect(node.getChild(i), out, depth + 1)
    }

    /** Excludes Chrome's own address bar / search box. */
    private fun isBrowserChrome(n: AccessibilityNodeInfo): Boolean {
        val id = n.viewIdResourceName ?: return false
        return id.contains("url_bar") || id.contains("search_box") || id.contains("omnibox")
    }

    private fun fields(): List<AccessibilityNodeInfo>? {
        visited = 0; classesSeen.clear()
        val roots = browserRoots()
        if (roots.isEmpty()) return null
        val list = mutableListOf<AccessibilityNodeInfo>()
        roots.forEach { collect(it, list) }
        val r = Rect()
        return list.map { n -> n.getBoundsInScreen(r); Triple(n, r.top, r.left) }
            .sortedWith(compareBy({ it.second }, { it.third }))
            .map { it.first }
    }

    /** Sets text of the [position]-th (0-based) input field on the page. */
    fun setField(position: Int, text: String): Result {
        val list = fields()
        if (list == null) return Result.NO_PAGE
        val node = list.getOrNull(position)
        if (node == null) {
            Toast.makeText(
                applicationContext,
                "Debug: inputs found=${list.size}, position=$position, nodes seen=$visited, types=${classesSeen.joinToString()}",
                Toast.LENGTH_LONG
            ).show()
            return Result.NO_FIELD
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) Result.OK else Result.FAILED
    }
}
