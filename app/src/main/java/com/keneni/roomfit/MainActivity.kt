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
    private var manualPaintView: PhotoPaintView? = null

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
                showBedForm()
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
        hero.addView(txt("9", 64f, Color.WHITE))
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
        tool("🛏  Bed / Furniture Fit", "Will it fit in the corner? See space left.", false) { showBedForm() }
        tool("🎨  Paint Colour", "Live camera wall preview, or use a photo.", false) {
            withCamera { showPaintAr() }
        }
        tool("💾  Saved", "${store.items().size} saved item(s) on this phone.", false) { showSaved() }

        tool("✋  Manual Tools (no AR)", "2D plan, photo paint, reference-object estimate.", false) { showReferenceMeasure() }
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

    private fun showReferenceMeasure() {
        val page = column()
        page.addView(header("Manual Tools", "No AR needed. Works on phones without ARCore."))
        gap(page)
        val c = card()
        c.addView(txt("Reference-object estimate", 20f, slate, true))
        c.addView(txt("Put a known object in the photo, for example A4 paper long side 29.7 cm. Measure both sizes on the photo in the same units. Estimate only, not an AR measurement.", 14f, muted))
        val (refBox, refField) = input("Reference real length (cm)", "29.7")
        val (refSizeBox, refSizeField) = input("Reference size on photo", "10")
        val (objBox, objField) = input("Object size on photo", "20")
        c.addView(refBox); c.addView(row(refSizeBox, objBox))
        val result = txt("Tap Estimate.", 18f, slate, true)
        c.addView(btn("Estimate", true) {
            val ref = refField.text.toString().toDoubleOrNull()
            val rs = refSizeField.text.toString().toDoubleOrNull()
            val os = objField.text.toString().toDoubleOrNull()
            result.text = if (ref == null || rs == null || os == null || rs <= 0)
                "Enter numbers above zero."
            else "Estimate: ${fmt(ref * os / rs / 100.0)}\nCheck with a real tape if you can."
        })
        c.addView(result)
        c.addView(row(
            btn("2D bed plan") { showBedManual(store.roomLength, store.roomWidth, 2.0, 1.6) },
            btn("Paint on photo") { showPaintManual() }
        ))
        page.addView(c)
        setScreen(ScrollView(this).apply { addView(page); setBackgroundColor(bg) })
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
        if (Build.VERSION.SDK_INT < 26 || ar.width == 0 || ar.height == 0) { done(null); return }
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

    // ---------- bed / furniture fit ----------
    private fun fitText(roomL: Double, roomW: Double, itemL: Double, itemW: Double): String {
        val r = Geometry.fit(roomL, roomW, itemL, itemW)
        return if (!r.fits) {
            "✗ Does not fit\nRoom ${fmt(roomL)} × ${fmt(roomW)} · Item ${fmt(itemL)} × ${fmt(itemW)}\n" +
            "Try a smaller size, or check the room measurement again."
        } else {
            "✓ Fits — ${r.bestOrientation}\n" +
            "Space left: ${fmt(max(0.0, r.remainingLength))} × ${fmt(max(0.0, r.remainingWidth))} around it\n" +
            "Widest walkway: ${fmt(r.widestWalkway)}" +
            (if (r.tight) "\n⚠ Tight: less than 60 cm walkway. Door swing may be blocked." else "") +
            "\nFloor area left: ${Geometry.formatArea(r.remainingArea, store.unit)} of ${Geometry.formatArea(r.roomArea, store.unit)}"
        }
    }

    private fun showBedForm() {
        val page = column()
        page.addView(header("Bed / Furniture Fit",
            "Enter sizes in ${store.unit}. This calculator works with or without AR."))
        gap(page)
        val c = card()
        val (roomLBox, roomLField) = input("Room length (${store.unit})", Geometry.toDisplay(store.roomLength, store.unit))
        val (roomWBox, roomWField) = input("Room width (${store.unit})", Geometry.toDisplay(store.roomWidth, store.unit))
        val (bedLBox, bedLField) = input("Bed / item length (${store.unit})", Geometry.toDisplay(2.0, store.unit))
        val (bedWBox, bedWField) = input("Bed / item width (${store.unit})", Geometry.toDisplay(1.6, store.unit))
        c.addView(row(roomLBox, roomWBox))
        c.addView(row(bedLBox, bedWBox))
        val presets = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Single" to (1.9 to 0.9), "Double" to (1.9 to 1.4),
               "Queen" to (2.0 to 1.6), "King" to (2.0 to 1.8)).forEach { (name, size) ->
            presets.addView(btn(name) {
                bedLField.setText(Geometry.toDisplay(size.first, store.unit))
                bedWField.setText(Geometry.toDisplay(size.second, store.unit))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
        }
        c.addView(HorizontalScrollView(this).apply { addView(presets) })
        val result = txt("Tap Check fit.", 17f, slate)
        fun readSizes(): DoubleArray? {
            val rl = Geometry.parseToMetres(roomLField.text.toString(), store.unit)
            val rw = Geometry.parseToMetres(roomWField.text.toString(), store.unit)
            val bl = Geometry.parseToMetres(bedLField.text.toString(), store.unit)
            val bw = Geometry.parseToMetres(bedWField.text.toString(), store.unit)
            if (rl == null || rw == null || bl == null || bw == null) {
                toast("Please enter all sizes as numbers above zero."); return null
            }
            store.roomLength = rl; store.roomWidth = rw
            return doubleArrayOf(rl, rw, bl, bw)
        }
        c.addView(btn("Check fit", true) {
            val s = readSizes() ?: return@btn
            result.text = fitText(s[0], s[1], s[2], s[3])
            result.setTextColor(if (Geometry.fit(s[0], s[1], s[2], s[3]).fits) green else red)
        })
        c.addView(result.apply { setPadding(0, dp(12), 0, dp(8)) })
        c.addView(row(
            btn("Show on floor (AR)") {
                val s = readSizes() ?: return@btn
                withCamera { showBedAr(s[0], s[1], s[2], s[3]) }
            },
            btn("2D plan") {
                val s = readSizes() ?: return@btn
                showBedManual(s[0], s[1], s[2], s[3])
            }
        ))
        c.addView(btn("Save this fit check") {
            val s = readSizes() ?: return@btn
            askTitle("Bed fit ${fmt(s[2])} × ${fmt(s[3])}") { title ->
                store.add("fit", title, fitText(s[0], s[1], s[2], s[3]))
            }
        })
        page.addView(c)
        gap(page)
        page.addView(txt(
            "Geometric fit is not the same as comfortable use. Keep walking space, " +
            "check the door can open, and measure the corner twice.", 13f, muted))
        setScreen(ScrollView(this).apply { addView(page); setBackgroundColor(bg) })
    }

    private fun showBedAr(roomL: Double, roomW: Double, itemL: Double, itemW: Double) {
        var center: Vec3? = null
        var angle = 0.0
        var length = itemL; var width = itemW
        lateinit var ui: ArUi
        fun refresh() {
            val c = center
            ui.ar.scene = if (c == null) ArScene() else ArScene(
                points = listOf(c),
                polygons = listOf(ArPoly(
                    Geometry.floorRectangle(c, length, width, angle),
                    floatArrayOf(0.24f, 0.49f, 0.70f, 0.45f)))
            )
            val fit = Geometry.fit(roomL, roomW, length, width)
            ui.result.text = if (c == null) "Tap the floor centre"
                else if (fit.fits) "✓ Fits · walkway ${fmt(fit.widestWalkway)}"
                else "✗ Does not fit"
            ui.result.textSize = 26f
            ui.result.setTextColor(if (c != null && !fit.fits) red else slate)
        }
        ui = arScaffold("Bed Fit on Floor", onHit = { point, _, planeType ->
            center = point
            ui.status.text = if (planeType.contains("VERTICAL"))
                "That looks like a wall. Tap the floor for the bed rectangle."
            else "Bed rectangle placed. Tap another floor point to move it."
            refresh()
        })
        ui.status.text = "Room ${fmt(roomL)} × ${fmt(roomW)} · Bed ${fmt(itemL)} × ${fmt(itemW)}. Tap the floor."
        ui.controls.addView(txt("Calculation uses the room size you entered. Rectangle shows the bed size on the floor.", 13f, slateSoft))
        ui.controls.addView(row(
            btn("⟲ Rotate") { angle -= 15.0; refresh() },
            btn("Rotate ⟳") { angle += 15.0; refresh() },
            btn("Swap L/W") { val t = length; length = width; width = t; refresh() }
        ))
        ui.controls.addView(row(
            btn("Back to sizes") { showBedForm() },
            btn("Save layout", true) {
                askTitle("Bed layout ${fmt(length)} × ${fmt(width)}") { title ->
                    store.add("fit", title,
                        fitText(roomL, roomW, length, width) +
                        "\nAngle ${angle.toInt()}°. AR position must be re-tapped after reopening; " +
                        "the app does not promise the rectangle returns to the exact same spot.")
                }
            },
            btn("Photo") {
                captureArPhoto(ui.ar) { path ->
                    askTitle("Bed on floor photo") { title ->
                        store.add("fit", title, fitText(roomL, roomW, length, width), path)
                    }
                }
            }
        ))
        refresh()
    }

    private fun showBedManual(roomL: Double, roomW: Double, itemL: Double, itemW: Double) {
        val page = column()
        page.addView(header("2D Room Plan", "Manual mode — no AR needed. Top view of the room."))
        gap(page)
        val c = card()
        val plan = RoomPlanView(this, roomL, roomW, itemL, itemW)
        c.addView(plan, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(340)))
        c.addView(txt(fitText(roomL, roomW, itemL, itemW), 16f, slate))
        c.addView(row(
            btn("Back to sizes") { showBedForm() },
            btn("Save", true) {
                askTitle("2D bed plan") { title ->
                    store.add("fit", title, fitText(roomL, roomW, itemL, itemW))
                }
            }
        ))
        page.addView(c)
        setScreen(ScrollView(this).apply { addView(page); setBackgroundColor(bg) })
    }

    // ---------- paint ----------
    private fun showPaintAr() {
        val corners = mutableListOf<Vec3>()
        var colorName = paintColors[2].first
        var colorHex = paintColors[2].second
        var alpha = 0.55f
        lateinit var ui: ArUi
        fun argb(): FloatArray {
            val c = Color.parseColor(colorHex)
            return floatArrayOf(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f, alpha)
        }
        fun refresh() {
            ui.ar.scene = ArScene(
                points = corners.toList(),
                lines = if (corners.size > 1) corners.zipWithNext { a, b -> a to b } else emptyList(),
                polygons = if (corners.size >= 3) listOf(ArPoly(corners.toList(), argb())) else emptyList()
            )
            ui.result.text = when (corners.size) {
                0 -> "Tap wall corner 1"
                1 -> "Tap corner 2"
                2 -> "Tap corner 3"
                3 -> "Tap corner 4"
                else -> colorName
            }
            ui.result.textSize = 28f
        }
        ui = arScaffold("Paint Colour", onHit = { point, _, planeType ->
            if (corners.size >= 4) {
                ui.status.text = "Wall marked. Choose a colour, or Clear to mark again."
                return@arScaffold
            }
            corners.add(point)
            ui.status.text = when {
                corners.size < 4 -> "Corner ${corners.size} set. Tap the next corner, going around the wall."
                planeType.contains("HORIZONTAL") -> "Wall marked, but that point looked like floor. Clear and tap wall corners."
                else -> "Wall marked ✓ Choose a colour. Windows/doors inside the shape will also be tinted in v1."
            }
            refresh()
        })
        ui.status.text = "Tap the 4 wall corners in order, going around the wall."
        val colorRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        paintColors.forEach { (name, hex) ->
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(Color.parseColor(hex))
                    setStroke(dp(2), slate)
                }
                contentDescription = name
                setOnClickListener {
                    colorName = name; colorHex = hex
                    ui.status.text = "$name selected. Screen colour is a preview only."
                    refresh()
                }
            }
            colorRow.addView(swatch, LinearLayout.LayoutParams(dp(46), dp(46))
                .apply { setMargins(dp(5), dp(8), dp(5), dp(8)) })
        }
        ui.controls.addView(HorizontalScrollView(this).apply { addView(colorRow) })
        ui.controls.addView(txt("Colour strength", 13f, muted, true))
        ui.controls.addView(SeekBar(this).apply {
            max = 85; progress = 55
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    alpha = (value.coerceIn(10, 85)) / 100f; refresh()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })
        ui.controls.addView(row(
            btn("Undo") { if (corners.isNotEmpty()) corners.removeAt(corners.size - 1); refresh() },
            btn("Clear") { corners.clear(); refresh() },
            btn("Photo mode") { showPaintManual() }
        ))
        ui.controls.addView(row(
            btn("Save colour", true) {
                askTitle("Paint: $colorName") { title ->
                    store.add("paint", title,
                        "$colorName ($colorHex), strength ${(alpha * 100).toInt()}%. " +
                        "Preview only — real paint looks different in real light.")
                }
            },
            btn("Save photo") {
                captureArPhoto(ui.ar) { path ->
                    askTitle("Paint preview: $colorName") { title ->
                        store.add("paint", title, "$colorName ($colorHex) live preview photo.", path)
                    }
                }
            }
        ))
        refresh()
    }

    private fun showPaintManual() {
        val page = column()
        page.addView(header("Paint on a Photo",
            "Manual mode. Pick a room photo, tap the 4 wall corners, choose a colour."))
        gap(page)
        val c = card()
        val view = PhotoPaintView(this)
        manualPaintView = view
        c.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(380)))
        val status = txt("First pick a photo.", 15f, muted)
        c.addView(status)
        val colorRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        paintColors.forEach { (name, hex) ->
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(Color.parseColor(hex))
                    setStroke(dp(2), slate)
                }
                setOnClickListener {
                    view.paintColor = Color.parseColor(hex); view.colorName = name
                    status.text = "$name selected."
                    view.invalidate()
                }
            }
            colorRow.addView(swatch, LinearLayout.LayoutParams(dp(46), dp(46))
                .apply { setMargins(dp(5), dp(8), dp(5), dp(8)) })
        }
        c.addView(HorizontalScrollView(this).apply { addView(colorRow) })
        c.addView(row(
            btn("Pick photo", true) {
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
                startActivityForResult(Intent.createChooser(intent, "Pick room photo"), 20)
                status.text = "After picking, tap the 4 wall corners in order."
            },
            btn("Undo corner") { view.undo(); view.invalidate() },
            btn("Clear") { view.clearCorners(); view.invalidate() }
        ))
        c.addView(btn("Save preview") {
            val path = view.saveComposite(store.photoDir)
            askTitle("Paint on photo: ${view.colorName}") { title ->
                store.add("paint", title, "${view.colorName} preview on photo.", path)
            }
        })
        page.addView(c)
        setScreen(ScrollView(this).apply { addView(page); setBackgroundColor(bg) })
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(code, resultCode, data)
        if (code == 20 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    val bitmap = BitmapFactory.decodeStream(input)
                    if (bitmap != null) {
                        val scale = min(1f, 1600f / max(bitmap.width, bitmap.height))
                        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(
                            bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
                        else bitmap
                        manualPaintView?.setBitmap(scaled)
                        toast("Photo ready. Tap the 4 wall corners.")
                    }
                }
            }.onFailure { toast("Could not open that photo.") }
        }
    }

    // ---------- saved ----------
    private fun showSaved() {
        val page = column()
        page.addView(header("Saved", "Stored only on this phone. Tap an item to see it."))
        gap(page)
        val items = store.items()
        if (items.isEmpty()) {
            val c = card()
            c.addView(txt("Nothing saved yet.", 18f, slate, true))
            c.addView(txt("Measure a room, check a bed, or preview paint, then tap Save.", 15f, muted))
            page.addView(c)
        }
        val dateFmt = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
        items.forEach { item ->
            val c = card()
            c.isClickable = true
            c.addView(txt(when (item.type) {
                "measure" -> "📏 Measurement"; "fit" -> "🛏 Fit check"; "paint" -> "🎨 Paint"
                else -> item.type
            }, 13f, muted, true))
            c.addView(txt(item.title, 20f, ink, true))
            c.addView(txt(dateFmt.format(Date(item.createdAt)), 13f, muted))
            item.photoPath?.let { path ->
                val bmp = runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
                if (bmp != null) c.addView(ImageView(this).apply {
                    setImageBitmap(bmp); scaleType = ImageView.ScaleType.CENTER_CROP
                    background = rounded(cardWhite, 18); clipToOutline = true
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(180))
                    .apply { setMargins(0, dp(10), 0, dp(4)) })
            }
            c.setOnClickListener {
                AlertDialog.Builder(this)
                    .setTitle(item.title)
                    .setMessage(item.detail + "\n\n" + dateFmt.format(Date(item.createdAt)))
                    .setPositiveButton("Close", null)
                    .setNegativeButton("Delete") { _, _ ->
                        store.delete(item.id); toast("Deleted."); showSaved()
                    }
                    .show()
            }
            page.addView(c); gap(page, 12)
        }
        setScreen(ScrollView(this).apply { addView(page); setBackgroundColor(bg) })
    }
}
/** Top-view 2D room plan for manual mode. */
class RoomPlanView(
    context: android.content.Context,
    private val roomL: Double, private val roomW: Double,
    private val itemL: Double, private val itemW: Double
) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val fit = Geometry.fit(roomL, roomW, itemL, itemW)
        val pad = 36f
        val scale = min((width - pad * 2) / roomL.toFloat(), (height - pad * 2) / roomW.toFloat())
        val rw = roomL.toFloat() * scale; val rh = roomW.toFloat() * scale
        val left = (width - rw) / 2; val top = (height - rh) / 2
        val roomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EEF4F7"); style = Paint.Style.FILL
        }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#24465E"); style = Paint.Style.STROKE; strokeWidth = 5f
        }
        canvas.drawRoundRect(RectF(left, top, left + rw, top + rh), 18f, 18f, roomPaint)
        canvas.drawRoundRect(RectF(left, top, left + rw, top + rh), 18f, 18f, border)
        val useRotated = fit.bestOrientation.startsWith("Turn")
        val il = (if (useRotated) itemW else itemL).toFloat() * scale
        val iw = (if (useRotated) itemL else itemW).toFloat() * scale
        val bedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (fit.fits) Color.parseColor("#7FB2D9") else Color.parseColor("#E0A49A")
            style = Paint.Style.FILL
        }
        // Bed in the corner, as Keneni asked: corner fit first.
        canvas.drawRoundRect(RectF(left + 6, top + 6, left + 6 + min(il, rw - 12), top + 6 + min(iw, rh - 12)),
            14f, 14f, bedPaint)
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#173042"); textSize = 34f; typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText("BED", left + 24, top + 52, label)
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5B7183"); textSize = 28f
        }
        canvas.drawText("Room ${"%.2f".format(roomL)} × ${"%.2f".format(roomW)} m", left, top + rh + 34, small)
    }
}

/** Photo paint preview: tap 4 corners, translucent colour keeps photo light/texture. */
class PhotoPaintView(context: android.content.Context) : View(context) {
    private var bitmap: Bitmap? = null
    private val corners = mutableListOf<Pair<Float, Float>>() // normalised 0..1 in bitmap space
    var paintColor: Int = Color.parseColor("#A8C8E0")
    var colorName: String = "Sky Blue"

    fun setBitmap(b: Bitmap) { bitmap = b; corners.clear(); invalidate() }
    fun undo() { if (corners.isNotEmpty()) corners.removeAt(corners.size - 1) }
    fun clearCorners() { corners.clear() }

    private fun imageRect(): RectF? {
        val b = bitmap ?: return null
        val scale = min(width.toFloat() / b.width, height.toFloat() / b.height)
        val w = b.width * scale; val h = b.height * scale
        return RectF((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val rect = imageRect() ?: return true
            if (corners.size < 4 && rect.contains(event.x, event.y)) {
                corners.add(((event.x - rect.left) / rect.width()) to ((event.y - rect.top) / rect.height()))
                invalidate()
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bgPaint = Paint().apply { color = Color.parseColor("#EEF4F7") }
        canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), 24f, 24f, bgPaint)
        val b = bitmap; val rect = imageRect()
        if (b == null || rect == null) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#5B7183"); textSize = 34f; textAlign = Paint.Align.CENTER
            }
            canvas.drawText("Pick a room photo", width / 2f, height / 2f, p)
            return
        }
        canvas.drawBitmap(b, null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
        if (corners.size >= 3) {
            val path = Path()
            corners.forEachIndexed { i, (nx, ny) ->
                val x = rect.left + nx * rect.width(); val y = rect.top + ny * rect.height()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = paintColor; alpha = 140; style = Paint.Style.FILL
            })
        }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E8873A") }
        corners.forEach { (nx, ny) ->
            canvas.drawCircle(rect.left + nx * rect.width(), rect.top + ny * rect.height(), 14f, dot)
        }
    }

    fun saveComposite(dir: File): String? {
        val b = bitmap ?: return null
        val out = b.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        if (corners.size >= 3) {
            val path = Path()
            corners.forEachIndexed { i, (nx, ny) ->
                val x = nx * out.width; val y = ny * out.height
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = paintColor; alpha = 140; style = Paint.Style.FILL
            })
        }
        val file = File(dir, "paint-${System.currentTimeMillis()}.jpg")
        return runCatching {
            FileOutputStream(file).use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            file.absolutePath
        }.getOrNull()
    }
}
