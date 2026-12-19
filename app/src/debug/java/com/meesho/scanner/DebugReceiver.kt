package com.meesho.scanner

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Debug builds only: lets the CI emulator test drive the app without a camera. */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            "com.meesho.scanner.DEBUG_FILL" -> {
                ScanState.target = i.getIntExtra("idx", ScanState.filled)
                ScanController.onBarcode(c, i.getStringExtra("value") ?: "TEST")
            }
            "com.meesho.scanner.DEBUG_CLEAR" -> ScanController.clearLast(c)
            "com.meesho.scanner.DEBUG_RESET" -> ScanController.resetAll(c)
            "com.meesho.scanner.DEBUG_LOG" -> {
                Log.i("MeeshoDiag", "filled=${ScanState.filled} values=${ScanState.values.toList()} " +
                    "service=${ScanAccessibilityService.instance != null}")
                Diag.text().lines().forEach { Log.i("MeeshoDiag", it) }
            }
        }
    }
}
