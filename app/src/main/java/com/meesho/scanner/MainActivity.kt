package com.meesho.scanner

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged

class MainActivity : AppCompatActivity() {

    private lateinit var info: TextView
    private lateinit var logView: TextView
    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(32), dp(20), dp(20))
        }
        fun text(t: String, size: Float = 14f, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(6), 0, dp(6))
        }
        fun button(t: String, a: () -> Unit) = Button(this).apply { text = t; setOnClickListener { a() } }

        col.addView(text("Meesho Floating Scanner", 22f, true))
        info = text("")
        col.addView(info)

        col.addView(button("1. Allow display over other apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        col.addView(button("2. Enable accessibility service") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        col.addView(button("3. Allow camera & notifications") {
            val p = mutableListOf(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
            permLauncher.launch(p.toTypedArray())
        })
        col.addView(button("App info (for 'Allow restricted settings')") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })

        col.addView(text("Editable fields on the page to skip before Field 1 (0 if the 3 fields are the first inputs on the page):"))
        col.addView(EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(Prefs.getSkip(this@MainActivity).toString())
            doAfterTextChanged { Prefs.setSkip(this@MainActivity, it.toString().toIntOrNull() ?: 0) }
        })

        col.addView(button("Start floating scanner") { start() })
        col.addView(button("Stop floating scanner") {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
        })
        col.addView(text("The app only types into fields. It never presses Submit. You review and submit on the Meesho page."))

        col.addView(text("Diagnostics log", 16f, true))
        logView = TextView(this).apply {
            textSize = 10f; typeface = Typeface.MONOSPACE; setTextIsSelectable(true)
        }
        col.addView(logView)
        col.addView(button("Refresh log") { refresh() })
        col.addView(button("Copy log") {
            val cm = getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("log", Diag.text()))
            toast("Log copied")
        })
        col.addView(button("Clear log") { Diag.clear(); refresh() })

        setContentView(ScrollView(this).apply { addView(col) })
    }

    private fun start() {
        when {
            !Settings.canDrawOverlays(this) -> toast("Grant overlay permission first")
            !isAccessibilityEnabled(this) -> toast("Enable the accessibility service first")
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ->
                toast("Grant camera permission first")
            else -> {
                ContextCompat.startForegroundService(this, Intent(this, OverlayService::class.java))
                toast("Overlay started. Open Meesho in Chrome.")
            }
        }
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()
    private fun mark(ok: Boolean) = if (ok) "✅" else "❌"

    private fun refresh() {
        val cam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val notif = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        info.text = "${mark(Settings.canDrawOverlays(this))} Overlay permission\n" +
            "${mark(isAccessibilityEnabled(this))} Accessibility service\n" +
            "${mark(ScanAccessibilityService.instance != null)} Service connected\n" +
            "${mark(cam)} Camera\n${mark(notif)} Notifications\n" +
            "${mark(OverlayService.running)} Overlay running"
        logView.text = Diag.text()
    }

    override fun onResume() { super.onResume(); refresh() }
}
