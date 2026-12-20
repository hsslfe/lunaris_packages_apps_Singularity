/*
 * SPDX-FileCopyrightText: The Resurrected Remix Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.screenoff

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.format.DateFormat
import java.util.Locale
import kotlin.math.max

internal object ScreenOffScene {
    private const val COLUMNS = 4
    private const val ROWS = 3

    fun build(context: Context, width: Int, height: Int, top: Int, bottom: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val w = width.toFloat()
        val h = height.toFloat()

        val wall = try {
            WallpaperManager.getInstance(context).drawable?.mutate()
        } catch (e: RuntimeException) {
            null
        }
        if (wall != null && wall.intrinsicWidth > 0 && wall.intrinsicHeight > 0) {
            val scale = max(w / wall.intrinsicWidth, h / wall.intrinsicHeight)
            val dx = ((wall.intrinsicWidth * scale - w) / 2).toInt()
            val dy = ((wall.intrinsicHeight * scale - h) / 2).toInt()
            wall.setBounds(-dx, -dy, width + dx, height + dy)
            wall.draw(canvas)
        } else {
            paint.shader = LinearGradient(0f, 0f, 0f, h, top, bottom, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
        }

        val now = System.currentTimeMillis()
        val clock = h * 0.2f
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.setShadowLayer(w * 0.03f, 0f, w * 0.008f, 0x66000000)
        paint.textSize = w * 0.25f
        val time = if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"
        canvas.drawText(DateFormat.format(time, now).toString(), w / 2f, clock, paint)
        paint.textSize = w * 0.062f
        val date = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd")
        canvas.drawText(DateFormat.format(date, now).toString(), w / 2f, clock + w * 0.1f, paint)
        paint.clearShadowLayer()

        val size = w * 0.15f
        val side = w * 0.07f
        val cell = (w - side * 2f) / COLUMNS
        val dock = h - w * 0.2f
        val pitch = w * 0.25f
        val lowest = dock - w * 0.31f
        val rows = (((lowest - clock - w * 0.25f) / pitch).toInt() + 1).coerceIn(0, ROWS)
        paint.color = 0x38FFFFFF
        canvas.drawRoundRect(
            side * 0.6f,
            dock - w * 0.115f,
            w - side * 0.6f,
            dock + w * 0.115f,
            w * 0.08f,
            w * 0.08f,
            paint,
        )
        icons(context, COLUMNS * (rows + 1)).forEachIndexed { i, icon ->
            val row = i / COLUMNS
            val x = side + cell * (i % COLUMNS + 0.5f)
            val y = if (row == 0) dock else lowest - (rows - row) * pitch
            icon.setBounds(
                Math.round(x - size / 2f),
                Math.round(y - size / 2f),
                Math.round(x + size / 2f),
                Math.round(y + size / 2f),
            )
            icon.draw(canvas)
        }
        return bitmap
    }

    private fun icons(context: Context, count: Int): List<Drawable> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps =
            try {
                pm.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))
            } catch (e: RuntimeException) {
                emptyList()
            }
        val seen = HashSet<String>()
        val icons = ArrayList<Drawable>()
        for (app in apps.sortedBy { it.activityInfo.packageName }) {
            if (icons.size >= count) break
            if (!seen.add(app.activityInfo.packageName)) continue
            try {
                icons.add(app.loadIcon(pm))
            } catch (e: RuntimeException) {
                continue
            }
        }
        return icons
    }
}
