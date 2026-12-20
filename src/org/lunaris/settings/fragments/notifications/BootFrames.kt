// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.notifications

import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Only retain ZIP metadata. Preserve the preview's part order, cropping and frame duration. */
internal class BootFrames(private val zip: ZipFile) {
    data class Crop(val width: Int, val height: Int, val x: Int, val y: Int)
    data class Frame(val entry: ZipEntry, val crop: Crop?)
    private val whitespace = Regex("\\s+")
    private val description = lines("desc.txt", 65536, 1024).map { it.trim().split(whitespace) }
    private val fps = description.firstOrNull()?.getOrNull(2)?.toIntOrNull()?.takeIf { it > 0 } ?: 30
    val durationMs = maxOf(16, 1000 / fps).toLong()

    private fun lines(name: String, limit: Long, count: Int): List<String> {
        val entry = zip.getEntry(name)?.takeIf { it.size in 1L..limit } ?: return emptyList()
        return zip.getInputStream(entry).bufferedReader().useLines { it.take(count).toList() }
    }

    suspend fun frames(): List<Frame> {
        val context = currentCoroutineContext()
        val parts = description.drop(1).filter { it.size >= 4 && (it[0] == "p" || it[0] == "c") }
            .map { it[3] }.ifEmpty { listOf("part0") }
        val images = mutableMapOf<String, MutableList<ZipEntry>>()
        require(zip.size() <= 20000)
        for (entry in zip.entries().asSequence()) {
            context.ensureActive()
            if (entry.name.endsWith(".png", true) || entry.name.endsWith(".jpg", true)) {
                images.getOrPut(entry.name.substringBeforeLast('/')) { mutableListOf() }.add(entry)
            }
        }
        val result = mutableListOf<Frame>()
        for (part in parts) {
            context.ensureActive()
            val entries = images[part]?.sortedBy { it.name } ?: continue
            require(result.size + entries.size <= 20000)
            val trim = lines("$part/trim.txt", 524288, entries.size)
            for ((i, entry) in entries.withIndex()) {
                val values = trim.getOrNull(i)?.split('x', '+', limit = 5)?.map { it.trim().toIntOrNull() }
                val crop = if (values?.size == 4 && values.all { it != null }) {
                    Crop(values[0]!!, values[1]!!, values[2]!!, values[3]!!)
                } else null
                result.add(Frame(entry, crop))
            }
        }
        return result
    }
}
