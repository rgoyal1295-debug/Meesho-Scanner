package com.meesho.scanner

import android.os.Handler
import android.os.Looper

/** Process-wide scan progress shared by the overlay, scanner and accessibility service. */
object ScanState {
    const val TOTAL = 3
    @Volatile var filled = 0          // number of fields filled (0..3)
    @Volatile var target = 0          // index (0-based) the current scan will fill
    val values = arrayOfNulls<String>(TOTAL)

    var onChange: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    fun notifyChanged() { main.post { onChange?.invoke() } }
}
