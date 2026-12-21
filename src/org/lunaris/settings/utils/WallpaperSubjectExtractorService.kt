/*
 * Copyright (C) 2024-2026 Lunaris OS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.lunaris.settings.utils

import android.app.Service
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.Intent
import android.content.res.Configuration
import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Environment
import com.android.settings.R
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import org.lunaris.settings.utils.PortraitSegmenter

import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

import kotlin.math.roundToInt

private const val TAG = "WallpaperSubjectExtractorService"

private const val SETTING_AUTO_SUBJECT = "depth_wallpaper_auto_subject"
private const val SETTING_SUBJECT_URI = "depth_wallpaper_subject_image_uri"
private const val SETTING_DEPTH_ENABLED = "depth_wallpaper_enabled"

private const val DE_PHOTO_FILE = "wallpaper.jpg"
private const val FILE_PREFIX = "DEPTH_WALLPAPER_SUBJECT"
private const val SUBJECT_ALPHA_THRESHOLD = 128
private const val MIN_SUBJECT_RATIO = 0.02f

class WallpaperSubjectExtractorService : Service() {

    companion object {
        @JvmField
        val ACTION_EXTRACT_NOW = "org.lunaris.intent.action.EXTRACT_DEPTH_SUBJECT_NOW"
    }

    private val handler = Handler(Looper.getMainLooper())
    // A full-resolution decode and segmentation can outlive the debounce interval.
    // Serialize them and let the worker retire between wallpaper changes.
    private val worker = ThreadPoolExecutor(
        0, 1, 10L, TimeUnit.SECONDS, LinkedBlockingQueue<Runnable>()
    )
    @Volatile private var currentGeneration = 0
    @Volatile private var watching = false
    private var destroyed = false
    private data class Source(val which: Int, val id: Int, val width: Int, val height: Int)
    // Only the worker accesses the last successful static extraction.
    private var lastSource: Source? = null
    private var lastPath: String? = null
    private var pendingExtraction: Runnable? = null
    private var lastScreenW = 0
    private var lastScreenH = 0

    private val DEBOUNCE_DELAY_MS = 500L

    private val wallpaperChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (watching) scheduleExtraction()
        }
    }

    private val colorsListener =
        WallpaperManager.OnColorsChangedListener { _, which ->
            if (which and (WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK) != 0) {
                if (watching) scheduleExtraction()
            }
        }

    private val settingsObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            if (destroyed) return
            watchWallpaper(isAutoSubjectEnabled() && isDepthEnabled())
            if (watching) scheduleExtraction()
        }
    }

    private fun watchWallpaper(enabled: Boolean) {
        if (watching == enabled) return
        watching = enabled
        val manager = WallpaperManager.getInstance(this)
        if (enabled) {
            manager.addOnColorsChangedListener(colorsListener, handler)
            registerReceiver(wallpaperChangedReceiver,
                IntentFilter(Intent.ACTION_WALLPAPER_CHANGED), Context.RECEIVER_NOT_EXPORTED)
        } else {
            manager.removeOnColorsChangedListener(colorsListener)
            unregisterReceiver(wallpaperChangedReceiver)
        }
    }

    override fun onCreate() {
        super.onCreate()
        lastScreenW = resources.displayMetrics.widthPixels
        lastScreenH = resources.displayMetrics.heightPixels
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(SETTING_DEPTH_ENABLED), false, settingsObserver)
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(SETTING_AUTO_SUBJECT), false, settingsObserver)
        watchWallpaper(isAutoSubjectEnabled() && isDepthEnabled())
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val w = resources.displayMetrics.widthPixels
        val h = resources.displayMetrics.heightPixels
        if (w != lastScreenW || h != lastScreenH) {
            lastScreenW = w; lastScreenH = h
            if (watching) scheduleExtraction()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_EXTRACT_NOW) {
            scheduleExtraction(force = true)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        destroyed = true
        watchWallpaper(false)
        contentResolver.unregisterContentObserver(settingsObserver)
        pendingExtraction?.let { handler.removeCallbacks(it) }
        currentGeneration++
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun isDepthEnabled() =
        Settings.System.getInt(contentResolver, SETTING_DEPTH_ENABLED, 0) != 0

    private fun isAutoSubjectEnabled() =
        Settings.System.getInt(contentResolver, SETTING_AUTO_SUBJECT, 0) != 0

    private fun scheduleExtraction(force: Boolean = false) {
        pendingExtraction?.let { handler.removeCallbacks(it) }
        val gen = ++currentGeneration
        val runnable = Runnable {
            if (destroyed || (!force && !watching)) return@Runnable
            worker.queue.clear()
            worker.execute {
                try {
                    runExtraction(force, gen)
                } catch (e: Exception) {
                    Log.e(TAG, "Extraction threw unexpected exception", e)
                }
            }
        }
        pendingExtraction = runnable
        handler.postDelayed(runnable, if (force) 0L else DEBOUNCE_DELAY_MS)
    }

    private fun runExtraction(force: Boolean, gen: Int) {
        if (!force) {
            if (!isAutoSubjectEnabled() || !isDepthEnabled()) return
        }
        if (gen != currentGeneration) return

        val storageState = Environment.getExternalStorageState()
        if (storageState != Environment.MEDIA_MOUNTED) {
            Log.e(TAG, "External storage not mounted: $storageState")
            return
        }

        val wm = WallpaperManager.getInstance(this)
        val lockId = wm.getWallpaperId(WallpaperManager.FLAG_LOCK)
        val which = if (lockId > 0)
            WallpaperManager.FLAG_LOCK else WallpaperManager.FLAG_SYSTEM
        val isLive = wm.getWallpaperInfo(which) != null

        // Live wallpapers can change pixels without changing their wallpaper ID.
        val id = if (isLive) -1 else if (lockId > 0) lockId else wm.getWallpaperId(which)
        val metrics = resources.displayMetrics
        val bounds = getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds
        val source = Source(which, id, bounds?.width() ?: metrics.widthPixels,
            bounds?.height() ?: metrics.heightPixels)
        val path = lastPath
        if (!force && id > 0 && source == lastSource && path != null &&
            Settings.System.getString(contentResolver, SETTING_SUBJECT_URI) == path &&
            File(path).isFile) return

        val wallpaperBitmap = loadWallpaperBitmap(wm, which, isLive)
        if (wallpaperBitmap == null) {
            Log.e(TAG, "loadWallpaperBitmap returned null — cannot extract")
            return
        }
        if (gen != currentGeneration) {
            wallpaperBitmap.recycle()
            return
        }

        val (cropped, _) = centerCropToDisplay(wallpaperBitmap, source.width, source.height)
        if (cropped !== wallpaperBitmap && !wallpaperBitmap.isRecycled) wallpaperBitmap.recycle()
        if (gen != currentGeneration) {
            if (!cropped.isRecycled) cropped.recycle()
            return
        }

        val segmenter = PortraitSegmenter(this)
        try {
            if (gen != currentGeneration || (!force && !watching)) return
            segmenter.init()
            if (!segmenter.isReady()) {
                Log.e(TAG, "Shared subject extraction model unavailable")
                if (force) handler.post {
                    android.widget.Toast.makeText(this, R.string.depth_wallpaper_models_required,
                        android.widget.Toast.LENGTH_LONG).show()
                }
                return
            }
            if (gen != currentGeneration || (!force && !watching)) return
            val foreground = segmenter.segment(cropped)
            if (foreground == null) {
                Log.e(TAG, "segment() returned null — segmentation failed")
                return
            }
            if (gen != currentGeneration || (!force && !watching)) {
                foreground.recycle()
                return
            }

            if (!hasSubject(foreground)) {
                foreground.recycle()
                Log.i(TAG, "No significant subject in wallpaper")
                if (gen == currentGeneration && publishSubject("")) deleteSubjectsExcept(null)
                return
            }

            val saved = saveForeground(foreground)
            foreground.recycle()

            if (saved == null) {
                Log.e(TAG, "saveForeground() failed — check storage permissions and path")
                return
            }
            if (gen != currentGeneration || !publishSubject(saved.absolutePath)) {
                saved.delete()
                return
            }
            deleteSubjectsExcept(saved)
            lastSource = source
            lastPath = saved.absolutePath
        } finally {
            segmenter.release()
            if (!cropped.isRecycled) cropped.recycle()
        }
    }

    private fun hasSubject(foreground: Bitmap): Boolean {
        val width = foreground.width
        val height = foreground.height
        val required = (width.toLong() * height * MIN_SUBJECT_RATIO).toLong().coerceAtLeast(1L)
        val row = IntArray(width)
        var count = 0L
        for (y in 0 until height) {
            foreground.getPixels(row, 0, width, 0, y, width, 1)
            for (pixel in row) {
                if (Color.alpha(pixel) >= SUBJECT_ALPHA_THRESHOLD) count++
            }
            if (count >= required) return true
        }
        return false
    }

    private fun publishSubject(path: String): Boolean =
        Settings.System.putStringForUser(
            contentResolver,
            SETTING_SUBJECT_URI,
            path,
            UserHandle.USER_CURRENT,
        )

    private fun subjectDirectory() =
        File(Environment.getExternalStorageDirectory(), "Lunaris-OS/depthwallpaper")

    private fun deleteSubjectsExcept(keep: File?) {
        subjectDirectory().listFiles { _, name ->
            name.startsWith(FILE_PREFIX) && name.endsWith(".png") && name != keep?.name
        }?.forEach { it.delete() }
    }

    private fun saveForeground(foreground: Bitmap): File? {
        return try {
            val dir = subjectDirectory()

            if (!dir.exists()) {
                if (!dir.mkdirs()) {
                    Log.e(TAG, "Failed to create save directory")
                    return null
                }
            }

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val file = File(dir, "${FILE_PREFIX}_${stamp}.png")
            val temp = File(dir, ".${file.name}.tmp")

            try {
                FileOutputStream(temp).use { out ->
                    if (!foreground.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        Log.e(TAG, "Bitmap.compress() returned false")
                        return null
                    }
                }
                if (!temp.renameTo(file)) {
                    Log.e(TAG, "Failed to move subject into place")
                    return null
                }
            } finally {
                temp.delete()
            }

            file
        } catch (e: Exception) {
            Log.e(TAG, "saveForeground exception", e)
            null
        }
    }

    private fun loadWallpaperBitmap(wm: WallpaperManager, which: Int, isLive: Boolean): Bitmap? {
        if (isLive) {
            loadFromDeStorage()?.let { return it }
        }

        try {
            wm.getWallpaperFile(which)?.use { pfd ->
                BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor)?.let { return it }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Lock wallpaper load failed", e)
        }

        // The system drawable belongs to Home. A separate lock wallpaper must supply
        // its own pixels, otherwise its extracted subject would have a different crop.
        if (which == WallpaperManager.FLAG_LOCK) return null

        try {
            val drawable = wm.drawable
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                return drawable.bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }
        } catch (e: Exception) {
            Log.w(TAG, "WM drawable load failed", e)
        }

        if (!isLive) {
            loadFromDeStorage()?.let { return it }
        }

        Log.e(TAG, "All wallpaper loading strategies failed")
        return null
    }

    private fun loadFromDeStorage(): Bitmap? {
        return try {
            val file = File(createDeviceProtectedStorageContext().filesDir, DE_PHOTO_FILE)
            if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
        } catch (e: Exception) {
            Log.w(TAG, "DE storage load failed", e)
            null
        }
    }

    private fun centerCropToDisplay(bitmap: Bitmap, dstW: Int, dstH: Int): Pair<Bitmap, Rect> {
        val srcW = bitmap.width; val srcH = bitmap.height
        val fullRect = Rect(0, 0, srcW, srcH)

        if (dstW <= 0 || dstH <= 0) return Pair(bitmap, fullRect)

        val srcAR = srcW.toFloat() / srcH
        val dstAR = dstW.toFloat() / dstH

        val cropRect = if (srcAR > dstAR) {
            val cropW = (srcH * dstAR).roundToInt().coerceAtMost(srcW)
            val left = (srcW - cropW) / 2
            Rect(left, 0, left + cropW, srcH)
        } else {
            val cropH = (srcW / dstAR).roundToInt().coerceAtMost(srcH)
            val top = (srcH - cropH) / 2
            Rect(0, top, srcW, top + cropH)
        }

        if (cropRect.width() >= srcW - 2 && cropRect.height() >= srcH - 2) {
            return Pair(bitmap, fullRect)
        }

        return try {
            Pair(
                Bitmap.createBitmap(bitmap, cropRect.left, cropRect.top, cropRect.width(), cropRect.height()),
                cropRect
            )
        } catch (e: Exception) {
            Log.w(TAG, "Center-crop failed", e)
            Pair(bitmap, fullRect)
        }
    }
}
