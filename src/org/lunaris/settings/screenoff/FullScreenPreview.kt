/*
 * SPDX-FileCopyrightText: The Resurrected Remix Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.screenoff

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.TextureView
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.LifecycleOwner
import com.android.settings.R
import kotlin.math.roundToInt

/** Play the pending animation on a copy of this window without changing the power state. */
internal class FullScreenPreview(
    private val activity: ComponentActivity,
    owner: LifecycleOwner,
    private val onDismiss: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var overlay: TextureView? = null
    private var player: ScreenOffPreview? = null
    private var generation = 0
    private val timeout = Runnable { dismiss() }
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { dismiss() }
    }

    init {
        activity.onBackPressedDispatcher.addCallback(owner, back)
    }

    fun play(style: Int, speed: Int) {
        if (back.isEnabled) return
        val root = activity.window.decorView as ViewGroup
        val token = ++generation
        back.isEnabled = true
        main.postDelayed(timeout, 6000L)
        if (root.width == 0 || root.height == 0) return dismiss()
        // Bound the temporary texture on tablets and high-resolution displays.
        val scale = minOf(1f, 1920f / maxOf(root.width, root.height))
        try {
            val shot = Bitmap.createBitmap((root.width * scale).roundToInt().coerceAtLeast(1),
                (root.height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            PixelCopy.request(activity.window, shot, { result ->
                if (token != generation) {
                    shot.recycle()
                } else if (result != PixelCopy.SUCCESS || !root.isAttachedToWindow) {
                    shot.recycle()
                    failed()
                } else {
                    start(root, shot, style, speed)
                }
            }, main)
        } catch (_: IllegalArgumentException) {
            failed()
        } catch (_: OutOfMemoryError) {
            failed()
        }
    }

    private fun start(root: ViewGroup, shot: Bitmap, style: Int, speed: Int) {
        val surface = TextureView(activity).apply {
            isOpaque = false
            setOnClickListener { dismiss() }
        }
        overlay = surface
        player = ScreenOffPreview(surface, {}, emptyList(), { _, _ -> }, shot, {
            surface.animate().alpha(0f).setDuration(180L).withEndAction { dismiss() }.start()
        }) { error -> if (error) failed() }
        player?.update(style, speed, false)
        root.addView(surface, ViewGroup.LayoutParams(-1, -1))
        player?.resume()
    }

    private fun failed() {
        Toast.makeText(activity, R.string.lunaris_off_unavailable, Toast.LENGTH_SHORT).show()
        dismiss()
    }

    fun dismiss(resume: Boolean = true) {
        if (!back.isEnabled) return
        ++generation
        back.isEnabled = false
        main.removeCallbacks(timeout)
        player?.pause()
        player = null
        overlay?.let {
            it.animate().cancel()
            (it.parent as? ViewGroup)?.removeView(it)
        }
        overlay = null
        if (resume) onDismiss()
    }
}
