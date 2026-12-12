// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.notifications

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Never build an AnimationDrawable containing the entire uncompressed archive. */
internal object BootPreview {
    private val playback = Mutex()
    private const val MAX_IMAGE_BYTES = 16 * 1024 * 1024

    private fun frame(zip: ZipFile, entry: ZipEntry, side: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
        zip.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, options) }
        val length = maxOf(options.outWidth, options.outHeight)
        if (length !in 1..16384) return null
        while (length / options.inSampleSize > side) options.inSampleSize *= 2
        options.inJustDecodeBounds = false
        return zip.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun ZipEntry.image() = !isDirectory &&
        name.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "webp", "gif")

    suspend fun thumbnail(res: Resources, file: File): Drawable? = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext null
        ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().filter { it.image() }.take(12)
            for (entry in entries) {
                currentCoroutineContext().ensureActive()
                val b = frame(zip, entry, 96) ?: continue
                val step = maxOf(1, minOf(b.width, b.height) / 12)
                for (y in 0 until b.height step step) {
                    for (x in 0 until b.width step step) {
                        if (b.getPixel(x, y) and 0xffffff != 0) return@withContext BitmapDrawable(res, b)
                    }
                }
            }
            null
        }
    }

    suspend fun play(res: Resources, file: File, show: (Drawable) -> Unit) =
        withContext(Dispatchers.IO) {
            playback.withLock {
                ZipFile(file).use { zip ->
                    val entries = zip.entries().asSequence().filter { it.image() }.take(12001).toList()
                    require(entries.size in 1..12000)
                    val animated = entries.firstOrNull {
                        '/' !in it.name && (it.name.endsWith(".gif", true) || it.name.endsWith(".webp", true))
                    }
                    if (animated != null && animated.size in 1L..MAX_IMAGE_BYTES.toLong()) {
                        val bytes = ByteArray(animated.size.toInt())
                        zip.getInputStream(animated).use { java.io.DataInputStream(it).readFully(bytes) }
                        val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                        val drawable = ImageDecoder.decodeDrawable(source) { d, info, _ ->
                            val size = info.size
                            val ratio = minOf(1f, 480f / maxOf(size.width, size.height))
                            d.setTargetSize(maxOf(1, (size.width*ratio).toInt()),
                                maxOf(1, (size.height*ratio).toInt()))
                        }
                        withContext(Dispatchers.Main) { show(drawable) }
                        return@withLock
                    }
                    val desc = zip.getEntry("desc.txt")?.takeIf { it.size in 1L..65536L }?.let {
                        zip.getInputStream(it).bufferedReader().useLines { lines ->
                            lines.map { line -> line.trim().split(Regex("\\s+")) }.toList()
                        }
                    }.orEmpty()
                    val fps = desc.firstOrNull()?.getOrNull(2)?.toIntOrNull()?.coerceIn(1, 30) ?: 30
                    val parts = desc.drop(1).mapNotNull { it.getOrNull(3) }.distinct()
                        .withIndex().associate { it.value to it.index }
                    val ordered = entries.sortedWith(compareBy<ZipEntry> {
                        parts[it.name.substringBefore('/')] ?: Int.MAX_VALUE
                    }.thenBy { it.name })
                    for (entry in ordered) {
                        currentCoroutineContext().ensureActive()
                        val start = SystemClock.uptimeMillis()
                        val bitmap = frame(zip, entry, 480) ?: continue
                        withContext(Dispatchers.Main) { show(BitmapDrawable(res, bitmap)) }
                        delay(maxOf(1L, 1000L / fps - (SystemClock.uptimeMillis() - start)))
                    }
                }
            }
        }
}
