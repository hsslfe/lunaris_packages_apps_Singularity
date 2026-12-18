// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.unlock

import android.graphics.Point
import android.hardware.fingerprint.FingerprintManager
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.doOnLayout
import androidx.lifecycle.LifecycleOwner
import com.android.lunaris.waterripple.WaterRippleView
import com.android.systemui.biometrics.AuthRippleView
import kotlin.math.roundToInt

/** A transparent effect over the miniature scene or the current Settings window. */
internal class UnlockPreview(
    private val activity: ComponentActivity,
    owner: LifecycleOwner,
    private val scene: FrameLayout,
) {
    private var active: View? = null
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = stop()
    }
    private val timeout = Runnable { stop() }

    init {
        activity.onBackPressedDispatcher.addCallback(owner, back)
    }

    fun play(full: Boolean, style: Int, highRate: Boolean, fullscreenWater: Boolean) {
        stop()
        val host = if (full) activity.window.decorView as ViewGroup else scene
        if (!host.isAttachedToWindow || host.width == 0 || host.height == 0) return
        val effect = when (style) {
            WaterRippleView.EFFECT_WATER, WaterRippleView.EFFECT_WATERCOLOR ->
                WaterRippleView(activity).apply { setPreviewWindow(activity.window) }
            else -> AuthRippleView(activity, null)
        }
        active = effect
        if (full) {
            back.isEnabled = true
            effect.setOnClickListener { stop() }
        }
        // The sensor radius calculation needs the target bounds before playback.
        effect.visibility = View.INVISIBLE
        host.addView(effect, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        scene.postDelayed(timeout, 6000L)
        effect.doOnLayout {
            if (active !== effect) return@doOnLayout
            val point = origin(effect.width, effect.height)
            val done = Runnable { scene.post { if (active === effect) stop() } }
            when (effect) {
                is WaterRippleView -> {
                    val wide = fullscreenWater && style == WaterRippleView.EFFECT_WATER
                    effect.visibility = View.VISIBLE
                    val duration = if (wide) 1400L else 800L
                    val fallback = Runnable {
                        scene.post {
                            if (active !== effect || !host.isAttachedToWindow) return@post
                            val overlay = WaterPreviewFallback(activity, point,
                                style == WaterRippleView.EFFECT_WATERCOLOR)
                            active = overlay
                            host.removeView(effect)
                            if (full) overlay.setOnClickListener { stop() }
                            host.addView(overlay, ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT)
                            overlay.start(duration) {
                                scene.post { if (active === overlay) stop() }
                            }
                        }
                    }
                    effect.playUnlock(point.x.toFloat(), point.y.toFloat(),
                        duration, style, highRate, wide, done, fallback)
                }
                is AuthRippleView -> {
                    effect.setSensorLocation(point)
                    effect.playUnlockEffect(style, highRate, fullscreenWater, done)
                }
            }
        }
    }

    fun stop() {
        scene.removeCallbacks(timeout)
        back.isEnabled = false
        val effect = active ?: return
        active = null
        when (effect) {
            is AuthRippleView -> effect.cancelUnlockedRipple()
            is WaterRippleView -> effect.cancel()
        }
        (effect.parent as? ViewGroup)?.removeView(effect)
    }

    private val sensor by lazy {
        runCatching {
            val prop = activity.getSystemService(FingerprintManager::class.java)
                ?.sensorPropertiesInternal?.firstOrNull()
            prop?.getLocation(requireNotNull(scene.display).uniqueId)?.takeUnless {
                it.sensorLocationX == 0 && it.sensorLocationY == 0
            } ?: prop?.location
        }.getOrNull()
    }

    private fun origin(width: Int, height: Int): Point {
        val display = requireNotNull(scene.display)
        val mode = display.mode
        val location = sensor
        if (location == null || (location.sensorLocationX == 0 && location.sensorLocationY == 0)) {
            return Point(width / 2, height * 4 / 5)
        }
        val x = (location.sensorLocationX.toFloat() / mode.physicalWidth).coerceIn(0f, 1f)
        val y = (location.sensorLocationY.toFloat() / mode.physicalHeight).coerceIn(0f, 1f)
        fun point(u: Float, v: Float) = Point((width * u).roundToInt(), (height * v).roundToInt())
        return when (display.rotation) {
            Surface.ROTATION_90 -> point(y, 1f - x)
            Surface.ROTATION_180 -> point(1f - x, 1f - y)
            Surface.ROTATION_270 -> point(1f - y, x)
            else -> point(x, y)
        }
    }
}
