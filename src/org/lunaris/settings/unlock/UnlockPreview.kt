// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.unlock

import android.graphics.Point
import android.graphics.drawable.BitmapDrawable
import com.android.lunaris.waterripple.WaterRipplePreview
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
import com.android.systemui.biometrics.FingerprintMotion
import kotlin.math.roundToInt

/** A transparent effect over the miniature scene or the current Settings window. */
internal class UnlockPreview(
    private val activity: ComponentActivity,
    owner: LifecycleOwner,
    private val scene: FrameLayout,
) {
    private var active: View? = null
    private var playback: Any? = null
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
        val token = Any()
        playback = token
        val done = Runnable { scene.post { if (playback === token) stop() } }
        val effect: View = when (style) {
            WaterRippleView.EFFECT_WATER, WaterRippleView.EFFECT_WATERCOLOR ->
                WaterRipplePreview(activity, activity.window,
                    if (full) null else (scene.background as? BitmapDrawable)?.bitmap,
                    style, highRate, fullscreenWater, done)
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
            when (effect) {
                is WaterRipplePreview -> {
                    effect.visibility = View.VISIBLE
                    effect.play(point.x, point.y, FingerprintMotion.speed(activity))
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
        playback = null
        when (effect) {
            is AuthRippleView -> effect.cancelUnlockedRipple()
            is WaterRipplePreview -> effect.cancel()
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
