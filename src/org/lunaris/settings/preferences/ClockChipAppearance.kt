/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.preferences

import android.content.Context
import android.net.Uri
import android.os.UserHandle
import android.provider.Settings

/** Independent per-user profiles for preset and custom-gradient clock chips. */
data class ClockChipAppearance(
    val shape: Int = 0,
    val backgroundMode: Int = 0,
    val backgroundColor: Int = -12232092,
    val fillStart: Int = -38037,
    val fillEnd: Int = -11612732,
    val fillAngle: Int = 0,
    val backgroundOpacity: Int = 100,
    val radius: Int = -1,
    val outlineEnabled: Int = 0,
    val outlineMode: Int = 0,
    val outlineColor: Int = -16722451,
    val outlineStart: Int = -16719635,
    val outlineEnd: Int = -16740921,
    val outlineAngle: Int = 0,
    val outlineWidth: Int = 4,
    val outlineOpacity: Int = 100,
    val outlinePattern: Int = 0,
    val paddingX: Int = -1,
    val paddingY: Int = -1,
    val offsetX: Int = 0,
    val offsetY: Int = 0,
) {
    companion object {
        private const val PRESET = "statusbar_clock_chip_appearance_"
        private const val CUSTOM = "statusbar_clock_chip_custom_appearance_"
        private val defaults = linkedMapOf(
            "shape" to 0,
            "background_mode" to 0,
            "background_color" to -12232092,
            "fill_start" to -38037,
            "fill_end" to -11612732,
            "fill_angle" to 0,
            "background_opacity" to 100,
            "radius" to -1,
            "outline_enabled" to 0,
            "outline_mode" to 0,
            "outline_color" to -16722451,
            "outline_start" to -16719635,
            "outline_end" to -16740921,
            "outline_angle" to 0,
            "outline_width" to 4,
            "outline_opacity" to 100,
            "outline_pattern" to 0,
            "padding_x" to -1,
            "padding_y" to -1,
            "offset_x" to 0,
            "offset_y" to 0,
        )
        private fun prefix(style: Int) = if (style == 13) CUSTOM else PRESET

        @JvmStatic fun uris(): List<Uri> = listOf(PRESET, CUSTOM).flatMap { prefix ->
            defaults.keys.map { Settings.System.getUriFor(prefix + it) }
        }

        fun matchesProfile(uri: Uri, style: Int): Boolean =
            uri.lastPathSegment?.startsWith(prefix(style)) == true

        @JvmStatic fun defaultsFor(style: Int): Map<String, Int> =
            defaults.mapKeys { prefix(style) + it.key }

        @JvmStatic fun read(context: Context, style: Int): ClockChipAppearance {
            fun get(key: String) = Settings.System.getIntForUser(context.contentResolver,
                prefix(style) + key, defaults.getValue(key), UserHandle.USER_CURRENT)
            return ClockChipAppearance(
                shape = get("shape").coerceIn(0, 11),
                backgroundMode = get("background_mode").coerceIn(0, 3),
                backgroundColor = get("background_color"),
                fillStart = get("fill_start"),
                fillEnd = get("fill_end"),
                fillAngle = get("fill_angle").coerceIn(0, 360),
                backgroundOpacity = get("background_opacity").coerceIn(0, 100),
                radius = get("radius").coerceIn(-1, 28),
                outlineEnabled = get("outline_enabled").coerceIn(0, 1),
                outlineMode = get("outline_mode").coerceIn(0, 2),
                outlineColor = get("outline_color"),
                outlineStart = get("outline_start"),
                outlineEnd = get("outline_end"),
                outlineAngle = get("outline_angle").coerceIn(0, 360),
                outlineWidth = get("outline_width").coerceIn(0, 10),
                outlineOpacity = get("outline_opacity").coerceIn(0, 100),
                outlinePattern = get("outline_pattern").coerceIn(0, 2),
                paddingX = get("padding_x").coerceIn(-1, 32),
                paddingY = get("padding_y").coerceIn(-1, 12),
                offsetX = get("offset_x").coerceIn(-20, 20),
                offsetY = get("offset_y").coerceIn(-10, 10),
            )
        }
    }

}
