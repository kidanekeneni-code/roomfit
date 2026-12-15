package com.keneni.roomfit

import android.app.Activity
import android.content.Context
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.view.Surface
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.InstantPlacementPoint
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.UnavailableApkTooOldException
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableSdkTooOldException
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

data class ArPoly(val points: List<Vec3>, val color: FloatArray, val filled: Boolean = true)
data class ArScene(
    val points: List<Vec3> = emptyList(),
    val pointColor: FloatArray = floatArrayOf(0.95f, 0.55f, 0.20f, 1f),
    val lines: List<Pair<Vec3, Vec3>> = emptyList(),
    val lineColor: FloatArray = floatArrayOf(0.14f, 0.27f, 0.37f, 1f),
    val polygons: List<ArPoly> = emptyList()
)

interface ArListener {
    fun onArTapReceived() {}
    fun onArHit(point: Vec3, hitType: String, planeType: String)
    fun onArMiss(message: String)
    fun onArStatus(status: String, tracking: Boolean)
    fun onArError(message: String)
    fun onDepthChecked(supported: Boolean)
}

/**
 * Dedicated AR surface: ARCore session + OpenGL ES rendering.
 * Ordinary UI is drawn by Android on top of this view.
 */
class ArView(context: Context, private val listener: ArListener) :
    GLSurfaceView(context), GLSurfaceView.Renderer {

    @Volatile var scene: ArScene = ArScene()
    private val main = Handler(Looper.getMainLooper())
    private val taps = ConcurrentLinkedQueue<Pair<Float, Float>>()
    private var session: Session? = null
    private var cameraTextureId = 0
    private var bgProgram = 0
    private var shapeProgram = 0
    private var viewportW = 1
    private var viewportH = 1
    private var lastStatus = ""
    private var frameCount = 0
    private val anchors = mutableListOf<com.google.ar.core.Anchor>()
    @Volatile private var closed = false

    init {
        setEGLContextClientVersion(2)
        setRenderer(this)
        renderMode = RENDERMODE_CONTINUOUSLY
        preserveEGLContextOnPause = true
    }

    fun availability(): ArCoreApk.Availability =
        runCatching { ArCoreApk.getInstance().checkAvailability(context) }
            .getOrElse { ArCoreApk.Availability.UNKNOWN_ERROR }

    /** Returns true when an AR session is running. Call from the UI thread. */
    fun startAr(activity: Activity): Boolean {
        if (session != null) { resumeSession(); return true }
        try {
            when (availability()) {
                ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED,
                ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD -> {
                    val status = ArCoreApk.getInstance().requestInstall(activity, true)
                    if (status == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                        listener.onArError("Please install Google Play Services for AR, then open this screen again. Manual mode still works.")
                        return false
                    }
                }
                ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE -> {
                    listener.onArError("ARCore is not supported on this phone. Manual mode still works.")
                    return false
                }
                else -> Unit
            }
            val s = Session(context)
            val depthSupported = s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
            val config = Config(s).apply {
                planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                focusMode = Config.FocusMode.AUTO
                depthMode = if (depthSupported) Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
                lightEstimationMode = Config.LightEstimationMode.AMBIENT_INTENSITY
            }
            s.configure(config)
            session = s
            main.post { listener.onDepthChecked(depthSupported) }
            resumeSession()
            return true
        } catch (e: UnavailableArcoreNotInstalledException) {
            listener.onArError("Google Play Services for AR is not installed. Manual mode still works.")
        } catch (e: UnavailableUserDeclinedInstallationException) {
            listener.onArError("AR install was declined. Manual mode still works.")
        } catch (e: UnavailableApkTooOldException) {
            listener.onArError("Google Play Services for AR is too old. Please update it. Manual mode still works.")
        } catch (e: UnavailableSdkTooOldException) {
            listener.onArError("This app's AR library is too old for the phone service. Manual mode still works.")
        } catch (e: UnavailableDeviceNotCompatibleException) {
            listener.onArError("ARCore is not supported on this phone. Manual mode still works.")
        } catch (e: Exception) {
            listener.onArError("AR could not start: ${e.message ?: e.javaClass.simpleName}. Manual mode still works.")
        }
        return false
    }

    private fun resumeSession() {
        runCatching { session?.resume() }
        onResume()
    }

    fun pauseAr() {
        runCatching { session?.pause() }
        onPause()
    }

    fun closeAr() {
        closed = true
        pauseAr()
        anchors.forEach { runCatching { it.detach() } }
        anchors.clear()
        runCatching { session?.close() }
        session = null
    }

    fun queueTap(x: Float, y: Float) { taps.add(x to y); listener.onArTapReceived() }
    fun queueCenterTap() { queueTap(viewportW / 2f, viewportH / 2f) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.05f, 0.08f, 0.10f, 1f)
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        cameraTextureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        bgProgram = buildProgram(BG_VERTEX, BG_FRAGMENT)
        shapeProgram = buildProgram(SHAPE_VERTEX, SHAPE_FRAGMENT)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width; viewportH = height
        GLES20.glViewport(0, 0, width, height)
        val rotation = (context as? Activity)?.windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_0
        session?.setDisplayGeometry(rotation, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val s = session ?: return
        if (closed) return
        try {
            if (cameraTextureId != 0) s.setCameraTextureName(cameraTextureId)
            val rotation = (context as? Activity)?.windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_0
            s.setDisplayGeometry(rotation, viewportW, viewportH)
            val frame = s.update()
            drawBackground(frame)
            processTaps(frame)
            val camera = frame.camera
            val view = FloatArray(16); val proj = FloatArray(16); val vp = FloatArray(16)
            camera.getViewMatrix(view, 0)
            camera.getProjectionMatrix(proj, 0, 0.05f, 60f)
            Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
            if (camera.trackingState == TrackingState.TRACKING) drawScene(vp)
            reportStatus(frame)
        } catch (e: Exception) {
            // A single bad frame must not kill the screen.
        }
    }

    private fun reportStatus(frame: Frame) {
        frameCount++
        if (frameCount % 20 != 0) return
        val camera = frame.camera
        val tracked = session?.getAllTrackables(Plane::class.java)
            ?.filter { it.trackingState == TrackingState.TRACKING } ?: emptyList()
        val planes = tracked.size
        val floors = tracked.count { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
        val walls = tracked.count { it.type == Plane.Type.VERTICAL }
        val status = when (camera.trackingState) {
            TrackingState.TRACKING ->
                if (planes > 0) "Tracking good · floor surfaces: $floors · wall surfaces: $walls. Tap a point."
                else "Tracking… move the phone slowly so it finds the floor or wall."
            TrackingState.PAUSED -> "Tracking paused · ${camera.trackingFailureReason}. Move slowly, add light."
            else -> "Tracking stopped. Move the phone slowly in good light."
        }
        if (status != lastStatus) {
            lastStatus = status
            val tracking = camera.trackingState == TrackingState.TRACKING
            main.post { listener.onArStatus(status, tracking) }
        }
    }

    private fun processTaps(frame: Frame) {
        while (true) {
            val tap = taps.poll() ?: return
            if (frame.camera.trackingState != TrackingState.TRACKING) {
                main.post { listener.onArMiss("Tracking is not ready. Move the phone slowly in good light, then tap again.") }
                continue
            }
            val hits = runCatching { frame.hitTest(tap.first, tap.second) }.getOrElse { emptyList() }
            // Prefer real surfaces. Instant placement is only a last resort so
            // a tap always gives feedback; it is labelled estimated/weak.
            val hit = hits.firstOrNull { it.trackable is Plane && (it.trackable as Plane).isPoseInPolygon(it.hitPose) }
                ?: hits.firstOrNull { it.trackable is DepthPoint }
                ?: hits.firstOrNull { it.trackable is Plane }
                ?: hits.firstOrNull { it.trackable is Point }
                ?: hits.firstOrNull { it.trackable is InstantPlacementPoint }
            if (hit == null) {
                main.post { listener.onArMiss("No surface there yet. Point at the floor or wall and move slowly, then tap again.") }
                continue
            }
            val anchor = runCatching { hit.createAnchor() }.getOrNull()
            if (anchor != null) anchors.add(anchor)
            val pose = anchor?.pose ?: hit.hitPose
            val point = Vec3(pose.tx(), pose.ty(), pose.tz())
            val (type, planeType) = when (val t = hit.trackable) {
                is Plane -> "surface" to t.type.name
                is DepthPoint -> "depth" to ""
                is InstantPlacementPoint -> "estimated point" to ""
                else -> "feature point" to ""
            }
            main.post { listener.onArHit(point, type, planeType) }
        }
    }

    private fun drawBackground(frame: Frame) {
        if (bgProgram == 0) return
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(bgProgram)
        val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val inUv = bufferOf(quad)
        val outUv = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        runCatching {
            frame.transformCoordinates2d(
                Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, inUv,
                Coordinates2d.TEXTURE_NORMALIZED, outUv
            )
        }
        val posLoc = GLES20.glGetAttribLocation(bgProgram, "a_Position")
        val uvLoc = GLES20.glGetAttribLocation(bgProgram, "a_TexCoord")
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, bufferOf(quad))
        GLES20.glEnableVertexAttribArray(uvLoc)
        outUv.position(0)
        GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, 0, outUv)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTextureId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(bgProgram, "u_Texture"), 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(uvLoc)
        GLES20.glDepthMask(true)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun drawScene(vp: FloatArray) {
        if (shapeProgram == 0) return
        val sc = scene
        GLES20.glUseProgram(shapeProgram)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(shapeProgram, "u_Mvp"), 1, false, vp, 0)
        // Polygons first (paint / furniture), then lines, then points.
        for (poly in sc.polygons) {
            if (poly.points.size < 3) continue
            if (poly.filled) drawVertices(poly.points, GLES20.GL_TRIANGLE_FAN, poly.color)
            val outline = poly.color.copyOf().also { it[3] = 1f }
            drawVertices(poly.points, GLES20.GL_LINE_LOOP, outline)
        }
        if (sc.lines.isNotEmpty()) {
            drawVertices(sc.lines.flatMap { listOf(it.first, it.second) }, GLES20.GL_LINES, sc.lineColor)
        }
        if (sc.points.isNotEmpty()) {
            drawVertices(sc.points, GLES20.GL_POINTS, sc.pointColor)
        }
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun drawVertices(points: List<Vec3>, mode: Int, color: FloatArray) {
        val data = FloatArray(points.size * 3)
        points.forEachIndexed { i, p -> data[i * 3] = p.x; data[i * 3 + 1] = p.y; data[i * 3 + 2] = p.z }
        val loc = GLES20.glGetAttribLocation(shapeProgram, "a_Position")
        GLES20.glUniform4fv(GLES20.glGetUniformLocation(shapeProgram, "u_Color"), 1, color, 0)
        GLES20.glEnableVertexAttribArray(loc)
        GLES20.glVertexAttribPointer(loc, 3, GLES20.GL_FLOAT, false, 0, bufferOf(data))
        if (mode == GLES20.GL_LINES || mode == GLES20.GL_LINE_LOOP) GLES20.glLineWidth(5f)
        GLES20.glDrawArrays(mode, 0, points.size)
        GLES20.glDisableVertexAttribArray(loc)
    }

    private fun bufferOf(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            .apply { put(data); position(0) }

    private fun buildProgram(vertex: String, fragment: String): Int {
        fun shader(type: Int, src: String): Int {
            val id = GLES20.glCreateShader(type)
            GLES20.glShaderSource(id, src); GLES20.glCompileShader(id)
            return id
        }
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, vertex))
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, fragment))
        GLES20.glLinkProgram(program)
        return program
    }

    companion object {
        private const val BG_VERTEX = """
            attribute vec4 a_Position;
            attribute vec2 a_TexCoord;
            varying vec2 v_TexCoord;
            void main() { gl_Position = a_Position; v_TexCoord = a_TexCoord; }
        """
        private const val BG_FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 v_TexCoord;
            uniform samplerExternalOES u_Texture;
            void main() { gl_FragColor = texture2D(u_Texture, v_TexCoord); }
        """
        private const val SHAPE_VERTEX = """
            uniform mat4 u_Mvp;
            attribute vec4 a_Position;
            void main() { gl_Position = u_Mvp * a_Position; gl_PointSize = 26.0; }
        """
        private const val SHAPE_FRAGMENT = """
            precision mediump float;
            uniform vec4 u_Color;
            void main() { gl_FragColor = u_Color; }
        """
    }
}
