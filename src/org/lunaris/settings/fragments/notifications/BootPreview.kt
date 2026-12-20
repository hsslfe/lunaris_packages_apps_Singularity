// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.notifications

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal object BootPreview {
    // A native decode may finish after cancellation. Never overlap two playback decoders.
    private val playback = Mutex()
    private val thumbnails = Mutex()
    private const val MAX_BYTES = 16L * 1024 * 1024

    private suspend fun read(file: File, lock: Mutex, block: suspend (ZipFile) -> Drawable?): Drawable? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                if (!file.isFile) return@withLock null
                try {
                    ZipFile(file).use { zip ->
                        require(zip.size() <= 20000)
                        block(zip)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("BootPreview", "Cannot preview ${file.name}", e)
                    null
                } catch (e: OutOfMemoryError) {
                    Log.w("BootPreview", "Insufficient memory for preview")
                    null
                }
            }
        }

    private fun target(side: Int, crop: BootFrames.Crop? = null) =
        ImageDecoder.OnHeaderDecodedListener { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            require(w in 1..16384 && h in 1..16384 && w.toLong() * h <= 32000000L)
            val ratio = minOf(1f, side.coerceIn(1, 1440).toFloat() / maxOf(w, h))
            val width = maxOf(1, (w * ratio).toInt())
            val height = maxOf(1, (h * ratio).toInt())
            decoder.setTargetSize(width, height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            if (crop != null) {
                val left = (maxOf(0, crop.x) * ratio).toInt()
                val top = (maxOf(0, crop.y) * ratio).toInt()
                val cw = (crop.width.coerceIn(0, w) * ratio).toInt()
                val ch = (crop.height.coerceIn(0, h) * ratio).toInt()
                if (left < width && top < height && cw > 0 && ch > 0) {
                    decoder.crop = Rect(left, top, minOf(width, left + cw), minOf(height, top + ch))
                }
            }
        }

    private suspend fun decode(res: Resources, zip: ZipFile, entry: ZipEntry, side: Int,
        crop: BootFrames.Crop? = null): Bitmap? {
        currentCoroutineContext().ensureActive()
        if (entry.size !in 1L..MAX_BYTES) return null
        return try {
            zip.getInputStream(entry).use {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(res, it), target(side, crop))
            }
        } catch (e: ImageDecoder.DecodeException) {
            null
        }
    }

    private suspend fun animated(zip: ZipFile): ZipEntry? {
        for (entry in zip.entries().asSequence()) {
            currentCoroutineContext().ensureActive()
            val name = entry.name
            if ('/' !in name && (name.endsWith(".gif", true) || name.endsWith(".webp", true))) {
                return entry
            }
        }
        return null
    }

    suspend fun thumbnail(res: Resources, file: File, size: Int): Drawable? = read(file, thumbnails) { zip ->
        val image = animated(zip)
        if (image != null) {
            return@read decode(res, zip, image, size)?.let { BitmapDrawable(res, it) }
        }
        for (frame in BootFrames(zip).frames()) {
            val bitmap = decode(res, zip, frame.entry, size) ?: continue
            if (meaningful(bitmap)) return@read BitmapDrawable(res, bitmap)
            bitmap.recycle() // Never handed to a View.
        }
        null
    }

    private fun meaningful(bitmap: Bitmap): Boolean {
        val step = maxOf(1, minOf(bitmap.width, bitmap.height) / 10)
        var visible = 0
        var count = 0
        for (x in 0 until bitmap.width step step) {
            for (y in 0 until bitmap.height step step) {
                val px = bitmap.getPixel(x, y)
                val rgb = (px shr 16 and 255) + (px shr 8 and 255) + (px and 255)
                if (px ushr 24 > 20 && rgb > 30) visible++
                count++
            }
        }
        return visible > count * .05f
    }

    suspend fun play(res: Resources, file: File, size: Int, show: (Drawable) -> Unit) {
        val single = read(file, playback) { zip ->
            val image = animated(zip)
            if (image != null && image.size in 1L..MAX_BYTES) {
                // AnimatedImageDrawable needs the encoded source after the ZIP closes.
                val bytes = ByteArray(image.size.toInt())
                zip.getInputStream(image).use { input ->
                    var offset = 0
                    while (offset < bytes.size) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(bytes, offset, minOf(65536, bytes.size - offset))
                        require(n > 0)
                        offset += n
                    }
                }
                currentCoroutineContext().ensureActive()
                return@read ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)),
                    target(size))
            }
            val sequence = BootFrames(zip)
            val frames = sequence.frames()
            val drawable = FrameDrawable()
            var shown = false
            do {
                var decoded = false
                for (frame in frames) {
                    val start = SystemClock.uptimeMillis()
                    val bitmap = decode(res, zip, frame.entry, size, frame.crop) ?: continue
                    withContext(Dispatchers.Main) {
                        drawable.update(bitmap)
                        if (!shown) show(drawable)
                        shown = true
                    }
                    decoded = true
                    delay(maxOf(1L, sequence.durationMs - (SystemClock.uptimeMillis() - start)))
                }
            } while (decoded && frames.size > 1)
            null
        }
        if (single != null) show(single)
    }

    // Keep one drawable for the entire selection. AnimatedContent only fades between styles.
    private class FrameDrawable : Drawable() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val dest = RectF()
        private var frame: Bitmap? = null

        fun update(bitmap: Bitmap) {
            frame = bitmap
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) {
            val b = frame ?: return
            val scale = minOf(bounds.width().toFloat() / b.width, bounds.height().toFloat() / b.height)
            val x = bounds.exactCenterX()
            val y = bounds.exactCenterY()
            val w = b.width * scale / 2
            val h = b.height * scale / 2
            dest.set(x - w, y - h, x + w, y + h)
            canvas.drawBitmap(b, null, dest, paint)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Deprecated in Android")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
