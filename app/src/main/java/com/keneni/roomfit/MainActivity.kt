package com.keneni.roomfit

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.google.ar.core.ArCoreApk
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var root: FrameLayout
    private var currentAr: ArView? = null
    private var onHome = true
    private var pendingCameraAction: (() -> Unit)? = null
    private var manualPaintView: View? = null

    private val bg = Color.parseColor("#DCE8EE")
    private val cardWhite = Color.parseColor("#FFFFFF")
    private val slate = Color.parseColor("#24465E")
    private val slateSoft = Color.parseColor("#3E6076")
    private val ink = Color.parseColor("#173042")
    private val muted = Color.parseColor("#5B7183")
    private val orange = Color.parseColor("#E8873A")
    private val green = Color.parseColor("#2E7D5B")
    private val red = Color.parseColor("#B3402E")

    private val paintColors = listOf(
        "Warm White" to "#F3EDE2", "Soft Cream" to "#EFE3C8", "Sky Blue" to "#A8C8E0",
        "Deep Blue" to "#2E5A88", "Sage Green" to "#A9BFA5", "Forest" to "#2F5D46",
        "Terracotta" to "#C46A4A", "Soft Pink" to "#E8C4C4", "Sun Yellow" to "#EFD27A",
        "Lavender" to "#C3BCE0", "Stone Grey" to "#B8BDC2", "Charcoal" to "#3A4148"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        root = FrameLayout(this).apply { setBackgroundColor(bg) }
        root.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }
        setContentView(root)
        showHome()
    }

    override fun onPause() { super.onPause(); currentAr?.pauseAr() }
    override fun onResume() {
        super.onResume()
        if (currentAr != null && hasCamera()) currentAr?.startAr(this)
    }
    override fun onDestroy() { currentAr?.closeAr(); super.onDestroy() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!onHome) showHome() else super.onBackPressed()
    }

    // ---------- small UI helpers ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int = 24): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun txt(text: String, size: Float = 16f, color: Int = ink, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setLineSpacing(0f, 1.15f)
        }
    private fun btn(text: String, primary: Boolean = false, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text; isAllCaps = false; textSize = 15f
            setTextColor(if (primary) Color.WHITE else slate)
            background = rounded(if (primary) slate else Color.parseColor("#E7EFF4"), 50)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            minHeight = dp(48)
            setOnClickListener { onClick() }
        }
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(cardWhite, 28)
        elevation = dp(3).toFloat()
        setPadding(dp(20), dp(18), dp(20), dp(18))
    }
    private fun column(padding: Int = 20): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(padding), dp(14), dp(padding), dp(28))
    }
    private fun gap(parent: LinearLayout, h: Int = 14) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(h)))
    }
    private fun row(vararg views: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        views.forEach { v ->
            addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
        }
    }
    private fun header(title: String, subtitle: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(btn("←  Home") { showHome() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(txt(title, 30f, slate, true).apply { setPadding(0, dp(10), 0, 0) })
        addView(txt(subtitle, 15f, muted))
    }
    private fun input(label: String, value: String): Pair<LinearLayout, EditText> {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(txt(label, 13f, muted, true))
        val field = EditText(this).apply {
            setText(value); textSize = 20f; setTextColor(ink)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            background = rounded(Color.parseColor("#EEF4F7"), 16)
            setPadding(dp(14), dp(10), dp(14), dp(10)); selectAll()
        }
        box.addView(field)
        return box to field
    }
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    private fun fmt(m: Double) = Geometry.format(m, store.unit)

    private fun setScreen(view: View, home: Boolean = false) {
        if (currentAr != null) { currentAr?.closeAr(); currentAr = null }
        onHome = home
        root.removeAllViews()
        root.addView(view, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun hasCamera() =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun withCamera(action: () -> Unit) {
        if (hasCamera()) action() else {
            pendingCameraAction = action
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 10)
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == 10) {
            val action = pendingCameraAction; pendingCameraAction = null
            if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) action?.invoke()
            else {
                toast("Camera permission is off. Manual tools still work.")
                showHome()
            }
        }
    }

    // ---------- home ----------
    private fun showHome() {
        val page = column()
        page.addView(txt("RoomFit", 38f, slate, true))
        page.addView(txt("Measure your room. Check your bed. See paint colours on your wall.", 16f, muted))
        gap(page, 18)
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = rounded(slate, 32); elevation = dp(4).toFloat()
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }
        hero.addView(txt("3", 64f, Color.WHITE))
        val heroText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), 0, 0, 0)
        }
        heroText.addView(txt("For many Android phones", 18f, Color.WHITE, true))
        heroText.addView(txt("AR where supported. Manual mode where not.", 13f, Color.parseColor("#C9DCE8")))
        hero.addView(heroText); page.addView(hero); gap(page, 14)

        val device = card()
        val availability = runCatching {
            ArCoreApk.getInstance().checkAvailability(this)
        }.getOrElse { ArCoreApk.Availability.UNKNOWN_ERROR }
        val arText = when (availability) {
            ArCoreApk.Availability.SUPPORTED_INSTALLED -> "ARCore: ready on this phone ✓"
            ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED -> "ARCore: supported, needs Google Play Services for AR install"
            ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD -> "ARCore: supported, service needs update"
            ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE -> "ARCore: not supported on this phone — manual mode will be used"
            else -> "ARCore: checking… open Measure to test"
        }
        device.addView(txt("Your phone", 13f, muted, true))
        device.addView(txt("${Build.MANUFACTURER} ${Build.MODEL}", 20f, ink, true))
        device.addView(txt(arText, 15f, slateSoft))
        device.addView(txt("Depth API: ${store.depthKnown}", 15f, slateSoft))
        device.addView(txt("Offline · No account · Everything saved on this phone", 13f, muted))
        device.addView(txt("Room size saved: ${fmt(store.roomLength)} × ${fmt(store.roomWidth)}", 14f, slateSoft))
        page.addView(device)
        gap(page)

        fun tool(title: String, sub: String, dark: Boolean, action: () -> Unit) {
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(if (dark) slate else cardWhite, 28)
                elevation = dp(3).toFloat(); setPadding(dp(22), dp(20), dp(22), dp(20))
                isClickable = true; setOnClickListener { action() }
            }
            c.addView(txt(title, 24f, if (dark) Color.WHITE else slate, true))
            c.addView(txt(sub, 15f, if (dark) Color.parseColor("#C9DCE8") else muted))
            page.addView(c); gap(page, 12)
        }
        tool("📏  Measure", "Tap two points with the camera. See the distance.", true) {
            withCamera { showMeasure() }
        }
        tool("🛏  Bed / Furniture Fit", "Will it fit in the corner? See space left.", false) { showPlaceholder("Bed / Furniture Fit", 4) }
        tool("🎨  Paint Colour", "Live camera wall preview, or use a photo.", false) {
            showPlaceholder("Paint Colour", 5)
        }
        tool("💾  Saved", "Saved items come in Phase 7.", false) { showPlaceholder("Saved", 7) }

        val unitCard = card()
        unitCard.addView(txt("Measurement unit", 15f, ink, true))
        unitCard.addView(row(
            btn(if (store.unit == "m") "● Metres" else "Metres") { store.unit = "m"; showHome() },
            btn(if (store.unit == "cm") "● Cm" else "Cm") { store.unit = "cm"; showHome() },
            btn(if (store.unit == "ft") "● Feet" else "Feet") { store.unit = "ft"; showHome() }
        ))
        page.addView(unitCard)
        gap(page)
        page.addView(txt(
            "Honest note: a phone camera is not a laser measure. Measure twice, " +
            "in good light, and keep a little extra space for a bed. " +
            "Paint colour on screen is a preview, not the exact paint colour.",
            13f, muted))
        val scroll = ScrollView(this).apply { addView(page); setBackgroundColor(bg) }
        setScreen(scroll, home = true)
    }


    private fun showPlaceholder(title: String, phase: Int) {
        val page = column()
        page.addView(header(title, "Coming in Phase $phase. We build one phase at a time."))
        gap(page)
        val c = card()
        c.addView(txt("Phase $phase", 34f, slate, true))
        c.addView(txt("This tool is not built yet in this phase.", 16f, muted))
        page.addView(c)
        setScreen(ScrollView(this).apply { addView(page); setBackgroundColor(bg) })
    }
    // ---------- AR scaffold ----------
    private class ArUi(
        val frame: FrameLayout, val ar: ArView,
        val status: TextView, val result: TextView, val controls: LinearLayout
    )

    private fun arScaffold(
        title: String,
        onHit: (Vec3, String, String) -> Unit,
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ): ArUi {
        lateinit var statusView: TextView
        lateinit var resultView: TextView
        val listener = object : ArListener {
            override fun onArTapReceived() {
                statusView.text = "Tap received — checking surface…"
            }
            override fun onArHit(point: Vec3, hitType: String, planeType: String) = onHit(point, hitType, planeType)
            override fun onArMiss(message: String) {
                statusView.text = message
                resultView.text = "No surface yet\nMove phone slowly,\nthen tap again"
                resultView.textSize = 24f
            }
            override fun onArStatus(status: String, tracking: Boolean) {
                statusView.text = status; onStatus(status, tracking)
            }
            override fun onArError(message: String) {
                statusView.text = message
                resultView.text = "Manual mode"
            }
            override fun onDepthChecked(supported: Boolean) {
                store.depthKnown = if (supported) "supported ✓" else "not supported (basic AR still works)"
            }
        }
        val ar = ArView(this, listener)
        ar.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) ar.queueTap(event.x, event.y)
            true
        }
        val frame = FrameLayout(this)
        frame.addView(ar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(8))
        }
        top.addView(btn("← Home") { showHome() })
        top.addView(txt("  $title", 20f, Color.WHITE, true).apply {
            setShadowLayer(6f, 0f, 2f, Color.BLACK)
        })
        frame.addView(top, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.argb(242, 255, 255, 255), 28)
            elevation = dp(6).toFloat()
            setPadding(dp(18), dp(14), dp(18), dp(16))
        }
        statusView = txt("Starting camera… move the phone slowly.", 14f, muted)
        resultView = txt("—", 34f, slate, true)
        val controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bottom.addView(statusView)
        bottom.addView(resultView)
        bottom.addView(controls)
        frame.addView(bottom, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
            .apply { setMargins(dp(12), 0, dp(12), dp(12)) })

        val reticle = txt("◎", 54f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setShadowLayer(8f, 0f, 2f, Color.BLACK)
        }
        frame.addView(reticle, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER))
        bottom.addView(btn("◎  Place point at centre", true) { ar.queueCenterTap() }, 0)
        setScreen(frame)
        currentAr = ar
        if (!ar.startAr(this)) {
            statusView.text = "AR is not available here. Use the manual tools below or go back Home."
        }
        return ArUi(frame, ar, statusView, resultView, controls)
    }

    private fun captureArPhoto(ar: ArView, done: (String?) -> Unit) {
        if (ar.width == 0 || ar.height == 0) { done(null); return }
        val bitmap = Bitmap.createBitmap(ar.width, ar.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(ar, bitmap, { result ->
            if (result == PixelCopy.SUCCESS) {
                val file = File(store.photoDir, "roomfit-${System.currentTimeMillis()}.jpg")
                runCatching {
                    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                }
                done(if (file.exists()) file.absolutePath else null)
            } else done(null)
        }, Handler(Looper.getMainLooper()))
    }

    private fun askTitle(defaultTitle: String, save: (String) -> Unit) {
        val field = EditText(this).apply { setText(defaultTitle); selectAll() }
        AlertDialog.Builder(this)
            .setTitle("Save on this phone")
            .setView(field)
            .setPositiveButton("Save") { _, _ ->
                save(field.text.toString().ifBlank { defaultTitle })
                toast("Saved ✓")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- measure ----------
    private fun showMeasure() {
        val points = mutableListOf<Vec3>()
        var lastHitType = ""
        lateinit var ui: ArUi
        fun refresh() {
            val lines = points.zipWithNext { a, b -> a to b }
            ui.ar.scene = ArScene(points = points.toList(), lines = lines)
            ui.result.text = when {
                points.isEmpty() -> "Tap point 1"
                points.size == 1 -> "Tap point 2"
                else -> {
                    val total = Geometry.polylineLength(points)
                    val a = points[points.size - 2]; val b = points.last()
                    val seg = Geometry.distance(a, b)
                    val floor = Geometry.horizontalDistance(a, b)
                    val height = abs(a.y - b.y).toDouble()
                    if (points.size == 2)
                        "${fmt(seg)}\nFloor ${fmt(floor)} · Height diff ${fmt(height)}"
                    else "Total ${fmt(total)}\nLast part ${fmt(seg)}"
                }
            }
            ui.result.textSize = if (points.size >= 2) 26f else 34f
        }
        ui = arScaffold("Measure", onHit = { point, hitType, _ ->
            points.add(point); lastHitType = hitType
            val quality = when {
                points.size < 2 -> "Point ${points.size} set ($hitType). Tap the next point."
                else -> {
                    val d = Geometry.distance(points[points.size - 2], points.last())
                    when {
                        hitType == "estimated point" -> "Quality: Weak — estimated point. Move slowly until a real surface is found, then measure again."
                        hitType == "feature point" -> "Quality: Fair — weak surface. Measure again to check."
                        d < 0.3 || d > 5.0 -> "Quality: Weak — very short or long. Measure again to check."
                        else -> "Quality: Good — still measure twice for a bed."
                    }
                }
            }
            ui.status.text = quality
            refresh()
        })
        ui.controls.addView(row(
            btn("Undo") { if (points.isNotEmpty()) points.removeAt(points.size - 1); refresh() },
            btn("Clear") { points.clear(); refresh() },
            btn("Save", true) {
                if (points.size < 2) { toast("Tap two points first."); return@btn }
                val total = Geometry.polylineLength(points)
                askTitle("Measurement ${fmt(total)}") { title ->
                    store.add("measure", title,
                        "Distance ${fmt(total)} · ${points.size} points · last hit: $lastHitType · " +
                        "Phone-camera estimate, not laser accuracy.")
                }
            },
            btn("Photo") {
                if (points.size < 2) { toast("Tap two points first."); return@btn }
                val total = Geometry.polylineLength(points)
                captureArPhoto(ui.ar) { path ->
                    askTitle("Measurement photo ${fmt(total)}") { title ->
                        store.add("measure", title, "Distance ${fmt(total)} with photo.", path)
                    }
                }
            }
        ))
        ui.controls.addView(row(
            btn("Use as room length") {
                if (points.size < 2) { toast("Tap two points first."); return@btn }
                store.roomLength = Geometry.horizontalDistance(points[points.size - 2], points.last())
                toast("Room length saved: ${fmt(store.roomLength)}")
            },
            btn("Use as room width") {
                if (points.size < 2) { toast("Tap two points first."); return@btn }
                store.roomWidth = Geometry.horizontalDistance(points[points.size - 2], points.last())
                toast("Room width saved: ${fmt(store.roomWidth)}")
            }
        ))
        refresh()
    }

}
