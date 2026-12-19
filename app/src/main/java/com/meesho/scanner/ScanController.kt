package com.meesho.scanner

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/** All user actions: scan, rescan, clear last, reset. Never submits anything. */
object ScanController {
    private val main = Handler(Looper.getMainLooper())
    private const val SETTLE_MS = 500L  // wait for Chrome to return to foreground

    private fun toast(c: Context, m: String) =
        Toast.makeText(c.applicationContext, m, Toast.LENGTH_SHORT).show()

    fun startScan(ctx: Context, rescan: Boolean) {
        val s = ScanState
        if (!isAccessibilityEnabled(ctx) || ScanAccessibilityService.instance == null) {
            toast(ctx, "Enable the accessibility service first (open the app)")
            return
        }
        if (!rescan && s.filled >= ScanState.TOTAL) {
            toast(ctx, "All 3 fields filled. Review & submit, or use Rescan / Clear / Reset")
            return
        }
        s.target = if (rescan) maxOf(s.filled - 1, 0) else s.filled
        ctx.startActivity(
            Intent(ctx, ScanActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
    }

    fun onBarcode(ctx: Context, value: String) {
        val app = ctx.applicationContext
        val idx = ScanState.target
        main.postDelayed({
            val svc = ScanAccessibilityService.instance
            if (svc == null) { toast(app, "Accessibility service not running"); return@postDelayed }
            when (svc.setField(Prefs.getSkip(app) + idx, value)) {
                ScanAccessibilityService.Result.OK -> {
                    ScanState.values[idx] = value
                    ScanState.filled = maxOf(ScanState.filled, idx + 1)
                    ScanState.notifyChanged()
                    toast(app, "Field ${idx + 1} ← $value")
                }
                ScanAccessibilityService.Result.NO_PAGE ->
                    toast(app, "Open the Meesho page in Chrome, then scan again")
                ScanAccessibilityService.Result.NO_FIELD ->
                    toast(app, "Field ${idx + 1} not found on the page (check 'skip fields' setting)")
                ScanAccessibilityService.Result.FAILED ->
                    toast(app, "Could not type into field ${idx + 1}")
            }
        }, SETTLE_MS)
    }

    fun clearLast(ctx: Context) {
        val s = ScanState
        if (s.filled == 0) { toast(ctx, "Nothing to clear"); return }
        val idx = s.filled - 1
        val r = ScanAccessibilityService.instance?.setField(Prefs.getSkip(ctx) + idx, "")
        if (r != ScanAccessibilityService.Result.OK) toast(ctx, "Couldn't clear field ${idx + 1} on page")
        s.values[idx] = null
        s.filled = idx
        s.notifyChanged()
    }

    fun resetAll(ctx: Context) {
        val s = ScanState
        val svc = ScanAccessibilityService.instance
        val skip = Prefs.getSkip(ctx)
        for (i in 0 until ScanState.TOTAL) svc?.setField(skip + i, "")
        s.values.fill(null)
        s.filled = 0
        s.notifyChanged()
        toast(ctx, "Reset: 0/3")
    }
}
