/*
 * SPDX-FileCopyrightText: The Resurrected Remix Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.screenoff

import android.animation.ValueAnimator
import com.android.systemui.biometrics.AnimationCycle
import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.animation.AccelerateDecelerateInterpolator
import com.android.internal.lunaris.ScreenOffRenderer
import com.android.internal.lunaris.ScreenOffShaders
import org.lunaris.settings.charging.ChargingUi
import kotlin.math.max

/** One GL worker per surface. A full-screen trial plays once using the Settings window. */
internal class ScreenOffPreview(
    private val view: TextureView,
    private val onStyle: (Int) -> Unit,
    private val styles: List<Int>,
    private val onThumbnail: (Int, Bitmap) -> Unit,
    private val snapshot: Bitmap? = null,
    private val onComplete: (() -> Unit)? = null,
    private val onError: (Boolean) -> Unit
) : TextureView.SurfaceTextureListener {
    private var worker: Worker? = null
    private var active = false
    private var style = 0
    private var speed = 100
    private var shuffle = false

    init {
        view.surfaceTextureListener = this
        view.surfaceTexture?.let { onSurfaceTextureAvailable(it, view.width, view.height) }
    }

    fun update(selection: Int, percent: Int, randomize: Boolean) {
        style = selection
        speed = percent
        shuffle = randomize
        if (active) worker?.play(style, speed, shuffle)
    }

    fun resume() {
        active = true
        worker?.play(style, speed, shuffle)
    }

    fun pause() {
        active = false
        worker?.pause()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        worker = Worker(surface, width, height)
        if (active) worker?.play(style, speed, shuffle)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        worker?.resize(width, height)
        if (active) worker?.play(style, speed, shuffle)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val old = worker ?: return true
        worker = null
        old.close()
        return false // Release the SurfaceTexture after EGL has disconnected.
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private inner class Worker(
        private val surface: SurfaceTexture,
        private var width: Int,
        private var height: Int
    ) {
        private val context = view.context.applicationContext
        private val thread = HandlerThread("LunarisScreenOffPreview").apply { start() }
        private val handler = Handler(thread.looper)
        private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        private var eglContext = EGL14.EGL_NO_CONTEXT
        private var window = EGL14.EGL_NO_SURFACE
        private var initialized = false
        private val texture = IntArray(1)
        private var renderer: ScreenOffRenderer? = null
        private var showing = -1
        private var startTime = 0L
        private var duration = 0L
        private var percent = 100
        private var randomize = false
        private val cycle = AnimationCycle(styles)
        private val curve = AccelerateDecelerateInterpolator()
        private val accent = context.getColor(android.R.color.system_accent1_500)
        private val button = buttonPosition(context)
        @Volatile private var generation = 0
        private var running = 0
        private var nextThumbnail = 0
        private val thumbnail = Runnable { renderThumbnail() }
        private val tick = Runnable { guarded { frame() } }
        private val finish = Runnable { if (running == generation) complete() }
        private var readback: java.nio.ByteBuffer? = null
        private var scratch: Bitmap? = null
        private val flip = android.graphics.Matrix().apply { setScale(1f, -1f) }

        fun play(selection: Int, speed: Int, shuffle: Boolean) {
            val token = ++generation
            handler.removeCallbacks(tick)
            handler.post {
                if (token != generation) return@post
                handler.removeCallbacks(tick)
                handler.removeCallbacks(finish)
                running = token
                guarded {
                    if (texture[0] == 0) setup()
                    percent = speed
                    val next = when {
                        !shuffle -> selection.also { cycle.reset(it) }
                        randomize && showing >= 0 -> showing // Speed or lifecycle refresh.
                        else -> cycle.next()
                    }
                    randomize = shuffle
                    begin(next)
                    handler.removeCallbacks(thumbnail)
                    if (nextThumbnail < styles.size) handler.post(thumbnail)
                }
            }
        }

        fun pause() {
            generation++
            handler.removeCallbacks(thumbnail)
            handler.removeCallbacks(tick)
            handler.removeCallbacks(finish)
        }

        fun resize(w: Int, h: Int) {
            handler.post {
                width = w
                height = h
                showing = -1
            }
        }

        private fun report(error: Boolean) {
            val token = running
            val current = showing
            view.post {
                if (worker === this && active && token == generation) {
                    onError(error)
                    if (!error) onStyle(current)
                }
            }
        }

        private inline fun guarded(action: () -> Unit) {
            try {
                action()
            } catch (e: RuntimeException) {
                Log.w("ScreenOffPreview", "Unable to draw preview", e)
                report(true)
                teardown()
            }
        }

        private fun begin(selection: Int) {
            if (selection != showing) {
                renderer?.release()
                val next = ScreenOffRenderer(false)
                renderer = next
                check(next.prepare(context, ScreenOffRenderer.modeForStyle(selection), width,
                    height, Surface.ROTATION_0, texture[0], TOP_DOWN, height * (1f - button), accent))
                showing = selection
            }
            duration = ScreenOffShaders.duration(selection) * percent / 100L
            report(false)
            if (!ValueAnimator.areAnimatorsEnabled()) {
                draw(0.55f)
                if (onComplete != null && running == generation) handler.postDelayed(finish, 500)
                return
            }
            draw(1f)
            val hold = if (onComplete == null) 650L else 120L
            startTime = SystemClock.uptimeMillis() + hold
            if (running == generation) handler.postDelayed(tick, hold)
        }

        private fun complete() {
            val token = running
            view.post {
                if (active && worker === this && generation == token) onComplete?.invoke()
            }
        }

        private fun frame() {
            if (generation != running) return
            val elapsed = SystemClock.uptimeMillis() - startTime
            if (elapsed >= duration + 250) {
                if (onComplete != null) {
                    complete()
                    return
                }
                begin(if (randomize) cycle.next() else showing)
                return
            }
            val t = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
            // begin() already submitted the first frame before the hold.
            if (t > 0f) draw(1f - curve.getInterpolation(t))
            if (running == generation) handler.postDelayed(tick, if (t >= 1f) 250 else 16)
        }

        // Render one small still at a time on the existing GL worker. Only live frames
        // swap buffers, so thumbnails never appear on the preview surface.
        private fun renderThumbnail() {
            if (running != generation || !initialized || nextThumbnail >= styles.size) return
            val id = styles[nextThumbnail++]
            val w = minOf(width, 96)
            val h = minOf(height, 208)
            val still = ScreenOffRenderer(false)
            try {
                if (still.prepare(context, ScreenOffRenderer.modeForStyle(id), w, h,
                        Surface.ROTATION_0, texture[0], TOP_DOWN, h * (1f - button), accent) &&
                    still.draw(.58f)) {
                    val raw = scratch?.takeIf { it.width == w && it.height == h } ?: run {
                        releaseReadback()
                        readback = java.nio.ByteBuffer.allocateDirect(w * h * 4)
                        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { scratch = it }
                    }
                    val pixels = checkNotNull(readback)
                    pixels.clear()
                    GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
                    pixels.rewind()
                    raw.copyPixelsFromBuffer(pixels)
                    // Only the flipped copy crosses the worker boundary.
                    val result = Bitmap.createBitmap(raw, 0, 0, w, h, flip, false)
                    view.post { if (worker === this) onThumbnail(id, result) }
                }
            } catch (e: RuntimeException) {
                Log.w("ScreenOffPreview", "Cannot render style " + id, e)
            } finally {
                still.release()
                GLES20.glViewport(0, 0, width, height)
            }
            if (running == generation && nextThumbnail < styles.size) {
                handler.postDelayed(thumbnail, 24L)
            } else {
                releaseReadback()
            }
        }

        private fun releaseReadback() {
            scratch?.recycle()
            scratch = null
            readback = null
        }

        private fun draw(level: Float) {
            check(renderer?.draw(level) == true && EGL14.eglSwapBuffers(display, window))
        }

        private fun setup() {
            check(EGL14.eglInitialize(display, null, 0, null, 0))
            initialized = true
            val attrs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) && count[0] > 0)
            eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            check(eglContext != EGL14.EGL_NO_CONTEXT)
            window = EGL14.eglCreateWindowSurface(display, configs[0], surface,
                intArrayOf(EGL14.EGL_NONE), 0)
            check(window != EGL14.EGL_NO_SURFACE)
            check(EGL14.eglMakeCurrent(display, window, window, eglContext))
            val colors = ChargingUi(context)
            val scene = snapshot ?: ScreenOffScene.build(context, width, height, colors.deep, colors.glow)
            try {
                GLES20.glGenTextures(1, texture, 0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0])
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, scene, 0)
            } finally {
                if (snapshot == null) scene.recycle()
            }
        }

        private fun teardown() {
            releaseReadback()
            renderer?.release()
            renderer = null
            showing = -1
            texture[0] = 0
            if (!initialized) return
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
            window = EGL14.EGL_NO_SURFACE
            eglContext = EGL14.EGL_NO_CONTEXT
            EGL14.eglTerminate(display)
            EGL14.eglReleaseThread()
            initialized = false
        }

        fun close() {
            pause()
            handler.post {
                try {
                    teardown()
                } finally {
                    surface.release()
                    thread.quitSafely()
                }
            }
        }
    }

    companion object {
        private val TOP_DOWN = floatArrayOf(
            1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f
        )

        private fun buttonPosition(context: Context): Float {
            try {
                val res = context.packageManager.getResourcesForApplication("com.android.systemui")
                val id = res.getIdentifier("physical_power_button_center_screen_location_y",
                    "dimen", "com.android.systemui")
                val metrics = context.resources.displayMetrics
                val height = max(metrics.widthPixels, metrics.heightPixels)
                if (id != 0 && height > 0) {
                    val y = res.getDimension(id) / height
                    if (y in 0.05f..0.95f) return y
                }
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                // Device has no SystemUI dimension overlay.
            }
            return 0.38f
        }
    }
}
