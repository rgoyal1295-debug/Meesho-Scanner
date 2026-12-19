package com.meesho.scanner

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small in-memory log shown in the app so problems can be diagnosed. */
object Diag {
    private val lines = ArrayDeque<String>()
    @Synchronized fun log(s: String) {
        val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        lines.addLast("$t $s")
        while (lines.size > 80) lines.removeFirst()
    }
    @Synchronized fun text(): String = if (lines.isEmpty()) "(no log yet)" else lines.joinToString("\n")
    @Synchronized fun clear() = lines.clear()
}

/**
 * Finds text inputs in Chrome and sets their text. Never clicks buttons, never submits.
 * Writes with SET_TEXT, verifies, and falls back to clipboard paste.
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

    override fun onServiceConnected() { instance = this; Diag.log("service connected") }
    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null; Diag.log("service unbound"); return super.onUnbind(intent)
    }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun browserRoots(): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        val desc = StringBuilder()
        try {
            for (w in windows) {
                val r = w.root
                desc.append("[type=${w.type} layer=${w.layer} active=${w.isActive} pkg=${r?.packageName}] ")
                if (r != null && r.packageName?.toString() in BROWSERS) out.add(r)
            }
        } catch (e: Exception) { Diag.log("windows error: ${e.message}") }
        if (out.isEmpty()) {
            val a = rootInActiveWindow
            Diag.log("no browser in windows: $desc activeRoot=${a?.packageName}")
            a?.takeIf { it.packageName?.toString() in BROWSERS }?.let { out.add(it) }
        }
        return out
    }

    private fun looksLikeInput(n: AccessibilityNodeInfo): Boolean {
        val cls = n.className?.toString() ?: ""
        if (cls.contains("EditText") || cls.contains("AutoComplete")) return true
        if (n.isEditable) return true
        if (n.inputType != 0 && n.isFocusable) return true
        return n.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
    }

    private fun isBrowserChrome(n: AccessibilityNodeInfo): Boolean {
        val id = n.viewIdResourceName ?: return false
        return id.contains("url_bar") || id.contains("search_box") || id.contains("omnibox")
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, depth: Int = 0) {
        if (node == null || depth > 120) return
        visited++
        if (looksLikeInput(node) && !isBrowserChrome(node)) {
            val r = Rect(); node.getBoundsInScreen(r)
            if (!r.isEmpty) out.add(node)
        }
        for (i in 0 until node.childCount) collect(node.getChild(i), out, depth + 1)
    }

    private fun fields(roots: List<AccessibilityNodeInfo>): List<AccessibilityNodeInfo> {
        visited = 0
        val list = mutableListOf<AccessibilityNodeInfo>()
        roots.forEach { collect(it, list) }
        val r = Rect()
        return list.map { n -> n.getBoundsInScreen(r); Triple(n, r.top, r.left) }
            .sortedWith(compareBy({ it.second }, { it.third }))
            .map { it.first }
    }

    private fun focusedInput(roots: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        for (r in roots) {
            val f = r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (f != null && looksLikeInput(f) && !isBrowserChrome(f)) return f
        }
        return null
    }

    private fun nodeText(n: AccessibilityNodeInfo): String {
        n.refresh()
        if (Build.VERSION.SDK_INT >= 26 && n.isShowingHintText) return ""
        return n.text?.toString() ?: ""
    }

    private fun matches(n: AccessibilityNodeInfo, text: String): Boolean {
        val cur = nodeText(n)
        return if (text.isEmpty()) cur.isEmpty() else cur.contains(text)
    }

    private fun dumpTree(roots: List<AccessibilityNodeInfo>) {
        var count = 0
        fun walk(n: AccessibilityNodeInfo?, d: Int) {
            if (n == null || count >= 40 || d > 60) return
            val cls = n.className?.toString()?.substringAfterLast('.') ?: "?"
            val interesting = n.isEditable || n.isFocusable || !n.text.isNullOrEmpty() || cls != "View"
            if (interesting) {
                val r = Rect(); n.getBoundsInScreen(r)
                Diag.log("  $cls ed=${n.isEditable} foc=${n.isFocusable} it=${n.inputType} t='${n.text?.toString()?.take(14)}' b=${r.flattenToString()}")
                count++
            }
            for (i in 0 until n.childCount) walk(n.getChild(i), d + 1)
        }
        roots.forEach { walk(it, 0) }
    }

    /** Sets text of the [position]-th (0-based) input field (or the focused input as fallback). */
    fun setField(position: Int, text: String): Result {
        val roots = browserRoots()
        if (roots.isEmpty()) {
            Diag.log("NO_PAGE: Chrome window not visible to the service")
            return Result.NO_PAGE
        }
        val list = fields(roots)
        var node = list.getOrNull(position)
        var how = "index $position of ${list.size}"
        if (node == null) {
            node = focusedInput(roots)
            how = "focused field"
        }
        if (node == null) {
            Diag.log("NO_FIELD: position=$position inputs=${list.size} nodes=$visited roots=${roots.size}")
            dumpTree(roots)
            Toast.makeText(applicationContext, "Field not found. Open the app and copy the log.", Toast.LENGTH_LONG).show()
            return Result.NO_FIELD
        }
        return write(node, text, how, if (how == "focused field") -1 else position)
    }

    /** Re-reads the position-th field from a fresh tree (node.refresh() can return stale text in Chrome). */
    private fun readFresh(position: Int): String? {
        val roots = browserRoots()
        if (roots.isEmpty()) return null
        val n = fields(roots).getOrNull(position) ?: return null
        return nodeText(n)
    }

    private fun write(node: AccessibilityNodeInfo, text: String, how: String, position: Int): Result {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok1 = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        Thread.sleep(300)
        val cur1 = if (position >= 0) readFresh(position) else nodeText(node)
        val v1 = cur1 != null && (if (text.isEmpty()) cur1.isEmpty() else cur1.contains(text))
        Diag.log("[$how] set_text ok=$ok1 read='${cur1?.take(30)}' verified=$v1")
        if (v1) return Result.OK
        if (text.isEmpty()) return if (ok1) Result.OK else Result.FAILED

        // Fallback: empty the field, then paste from the clipboard.
        var ok2 = false
        try {
            val clear = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clear)
            val cm = getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("scan", text))
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK) // this is a text input, not a button
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            ok2 = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        } catch (e: Exception) {
            Diag.log("paste error: ${e.message}")
        }
        Thread.sleep(300)
        val cur2 = if (position >= 0) readFresh(position) else nodeText(node)
        val v2 = cur2 != null && cur2.contains(text)
        Diag.log("[$how] paste ok=$ok2 read='${cur2?.take(30)}' verified=$v2")
        return if (v2 || ok1 || ok2) Result.OK else Result.FAILED
    }
}
