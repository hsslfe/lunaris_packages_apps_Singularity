// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.utils

import android.content.Context
import android.graphics.Rect
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.roundToInt

// Scale the whole shell, leaving the controls and scrolling viewport at native size.
internal class PhoneHeader(
    context: Context,
    private val choices: RecyclerView? = null,
    private val maxScale: Float = 1f,
) : FrameLayout(context), ViewTreeObserver.OnPreDrawListener {
    private var baseHeight = 0
    private var heightLimit = 0
    private var fittedHeight = 0
    private var checkSpace = false
    private val bounds = Rect()

    init {
        choices?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> checkSpace = true }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (choices != null) viewTreeObserver.addOnPreDrawListener(this)
    }

    override fun onDetachedFromWindow() {
        if (choices != null) viewTreeObserver.removeOnPreDrawListener(this)
        super.onDetachedFromWindow()
    }

    override fun onPreDraw(): Boolean {
        if (!checkSpace) return true
        checkSpace = false
        val list = choices ?: return true
        val manager = list.layoutManager ?: return true
        val last = manager.findViewByPosition(manager.itemCount - 1)
        // The list already excludes the toolbar, action row, margins and navigation insets.
        // Only use space below the last decorated row, keeping a small bottom gutter.
        var target = baseHeight
        if (last != null && !list.canScrollVertically(-1) && !list.canScrollVertically(1)) {
            list.getDecoratedBoundsWithMargins(last, bounds)
            val gutter = (8 * resources.displayMetrics.density).roundToInt()
            val spare = list.height - list.paddingBottom - bounds.bottom - gutter
            target = (height + spare).coerceIn(baseHeight, heightLimit)
        }
        fittedHeight = target
        if (height == target) return true
        // Remeasure before drawing so the user never sees the smaller starting size.
        requestLayout()
        return false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val natural = measuredHeight.coerceAtLeast(1)
        val available = MeasureSpec.getSize(heightMeasureSpec)
        val bounded = MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED
        baseHeight = if (bounded) minOf(natural, (available * .49f).roundToInt()) else natural
        heightLimit = baseHeight
        if (choices != null && bounded) {
            val phoneWidth = resources.getDimensionPixelSize(com.android.settings.R.dimen.phone_preview_screen_width)
            val widthScale = measuredWidth * .8f / phoneWidth
            heightLimit = minOf(available, (natural * minOf(maxScale, widthScale)).roundToInt())
                .coerceAtLeast(baseHeight)
        }
        val target = fittedHeight.coerceIn(baseHeight, heightLimit)
        val scale = target.toFloat() / natural
        getChildAt(0).apply {
            // Setting pivotY makes both axes explicit. Scale about the measured center.
            pivotX = measuredWidth / 2f
            pivotY = 0f
            scaleX = scale
            scaleY = scale
        }
        setMeasuredDimension(measuredWidth, target)
    }
}
