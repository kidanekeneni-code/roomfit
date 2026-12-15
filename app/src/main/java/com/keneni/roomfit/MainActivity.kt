package com.keneni.roomfit

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.ar.core.ArCoreApk

/**
 * Phase 0 only: device + ARCore verification.
 * The app is for many Android phones, not only Samsung. This screen checks
 * what THIS phone can do, so later phases can choose AR or manual mode.
 * No measurement, bed fit, paint or saved projects yet — those are later phases.
 */
class MainActivity : Activity() {
    private var arView: ArView? = null
    private var depthResult = "not checked yet"
    private var lastStatus = "AR test not started"
    private var lastHit = "no tap yet"
    private var onHome = true

    private val bg = Color.parseColor("#DCE8EE")
    private val slate = Color.parseColor("#24465E")
    private val ink = Color.parseColor("#173042")
    private val muted = Color.parseColor("#5B7183")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showHome()
    }
    override fun onPause() { super.onPause(); arView?.pauseAr() }
    override fun onResume() {
        super.onResume()
        if (arView != null && hasCamera()) arView?.startAr(this)
    }
    override fun onDestroy() { arView?.closeAr(); super.onDestroy() }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (!onHome) showHome() else super.onBackPressed() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int = 24) =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun txt(text: String, size: Float = 16f, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setLineSpacing(0f, 1.2f)
        }
    private fun btn(text: String, primary: Boolean = false, onClick: () -> Unit) =
        Button(this).apply {
            this.text = text; isAllCaps = false; textSize = 16f
            setTextColor(if (primary) Color.WHITE else slate)
            background = rounded(if (primary) slate else Color.parseColor("#E7EFF4"), 50)
            minHeight = dp(52); setPadding(dp(18), dp(10), dp(18), dp(10))
            setOnClickListener { onClick() }
        }
    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Color.WHITE, 28); elevation = dp(3).toFloat()
        setPadding(dp(20), dp(18), dp(20), dp(18))
    }
    private fun gap(parent: LinearLayout, h: Int = 14) =
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(h)))

    private fun deviceReport(): String {
        val am = getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val ramGb = mem.totalMem / (1024.0 * 1024 * 1024)
        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val freeGb = if (stat != null)
            stat.availableBlocksLong * stat.blockSizeLong / (1024.0 * 1024 * 1024) else 0.0
        val availability = runCatching {
            ArCoreApk.getInstance().checkAvailability(this)
        }.getOrElse { ArCoreApk.Availability.UNKNOWN_ERROR }
        val arText = when (availability) {
            ArCoreApk.Availability.SUPPORTED_INSTALLED -> "ARCore ready ✓"
            ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED ->
                "ARCore supported, Google Play Services for AR needs install"
            ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD ->
                "ARCore supported, service needs update"
            ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE ->
                "ARCore not supported on this phone — manual mode later"
            else -> "ARCore checking…"
        }
        return """
            Phone: ${Build.MANUFACTURER} ${Build.MODEL}
            Model code: ${Build.DEVICE} (${Build.PRODUCT})
            Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
            RAM: ${"%.1f".format(ramGb)} GB · Free storage: ${"%.1f".format(freeGb)} GB
            $arText
            Depth API: $depthResult
            Last AR status: $lastStatus
            Last tap hit: $lastHit
        """.trimIndent()
    }

    private fun showHome() {
        arView?.closeAr(); arView = null; onHome = true
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(28)); setBackgroundColor(bg)
        }
        page.addView(txt("RoomFit", 38f, slate, true))
        page.addView(txt("Phase 0 — Device check", 20f, slate, true))
        page.addView(txt(
            "For many Android phones, not only Samsung. " +
            "This phase only checks what this phone can do.", 15f, muted))
        gap(page, 18)
        val c = card()
        c.addView(txt("This phone", 13f, muted, true))
        c.addView(txt(deviceReport(), 16f, ink))
        page.addView(c); gap(page)
        page.addView(btn("▶  Start AR test", true) {
            if (hasCamera()) showArTest()
            else requestPermissions(arrayOf(Manifest.permission.CAMERA), 10)
        })
        gap(page, 10)
        page.addView(btn("Share / copy report") {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "RoomFit Phase 0 device report")
                putExtra(Intent.EXTRA_TEXT, deviceReport())
            }
            startActivity(Intent.createChooser(intent, "Send report"))
        })
        gap(page)
        val how = card()
        how.addView(txt("How to test", 17f, slate, true))
        how.addView(txt(
            "1. Tap Start AR test and allow camera.\n" +
            "2. Move phone slowly. Point at floor, then wall.\n" +
            "3. Read the bottom card: floor surfaces and wall surfaces.\n" +
            "4. Tap the floor. A marker should appear.\n" +
            "5. Tap the wall. A marker should appear.\n" +
            "6. Come back and send me a screenshot of this screen.",
            15f, ink))
        page.addView(how)
        setContentView(ScrollView(this).apply { addView(page); setBackgroundColor(bg) })
    }

    private fun hasCamera() =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == 10) {
            if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) showArTest()
            else Toast.makeText(this,
                "Camera permission is off. AR test cannot run; manual mode comes in a later phase.",
                Toast.LENGTH_LONG).show()
        }
    }

    private fun showArTest() {
        onHome = false
        lateinit var status: TextView
        lateinit var result: TextView
        val points = mutableListOf<Vec3>()
        val listener = object : ArListener {
            override fun onArHit(point: Vec3, hitType: String, planeType: String) {
                points.add(point)
                arView?.scene = ArScene(points = points.toList())
                lastHit = "$hitType ${if (planeType.isNotBlank()) "($planeType)" else ""} ✓"
                result.text = "Tap hit ✓\n$lastHit"
            }
            override fun onArMiss(message: String) { status.text = message }
            override fun onArStatus(s: String, tracking: Boolean) {
                status.text = s; lastStatus = s
            }
            override fun onArError(message: String) {
                status.text = message; lastStatus = message
                result.text = "AR not available\nManual mode in later phase"
            }
            override fun onDepthChecked(supported: Boolean) {
                depthResult = if (supported) "supported ✓"
                    else "not supported (basic AR can still work)"
                status.text = "Depth API: $depthResult"
            }
        }
        val ar = ArView(this, listener)
        arView = ar
        ar.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) ar.queueTap(event.x, event.y)
            true
        }
        val frame = FrameLayout(this)
        frame.addView(ar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(36), dp(14), dp(8))
        }
        top.addView(btn("← Back") { showHome() })
        top.addView(txt("  Phase 0 AR Test", 20f, Color.WHITE, true).apply {
            setShadowLayer(6f, 0f, 2f, Color.BLACK)
        })
        frame.addView(top, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.argb(242, 255, 255, 255), 28)
            elevation = dp(6).toFloat(); setPadding(dp(18), dp(14), dp(18), dp(16))
        }
        status = txt("Starting camera… move the phone slowly.", 15f, muted)
        result = txt("Point at floor, then wall.\nTap to place a marker.", 22f, slate, true)
        bottom.addView(status); bottom.addView(result)
        bottom.addView(btn("Clear markers") {
            points.clear(); ar.scene = ArScene()
        })
        frame.addView(bottom, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
            .apply { setMargins(dp(12), 0, dp(12), dp(12)) })
        setContentView(frame)
        if (!ar.startAr(this)) {
            status.text = "AR is not available on this phone. That is a valid Phase 0 result — manual mode will be built in a later phase."
        }
    }
}
