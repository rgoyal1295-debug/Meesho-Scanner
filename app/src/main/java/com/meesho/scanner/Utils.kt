package com.meesho.scanner

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    /** Number of editable fields on the page to skip before "Field 1". */
    fun getSkip(c: Context): Int = sp(c).getInt("skip", 0)
    fun setSkip(c: Context, v: Int) = sp(c).edit().putInt("skip", v.coerceIn(0, 50)).apply()
}

fun isAccessibilityEnabled(ctx: Context): Boolean {
    val enabled = Settings.Secure.getString(
        ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val me = ComponentName(ctx, ScanAccessibilityService::class.java).flattenToString()
    return enabled.split(':').any { it.equals(me, ignoreCase = true) }
}
