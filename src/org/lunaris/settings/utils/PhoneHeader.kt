// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.utils

import android.content.Context
import android.widget.FrameLayout
import kotlin.math.roundToInt

// Scale the whole shell, leaving the controls and scrolling viewport at native size.
internal class PhoneHeader(context: Context) : FrameLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val height = measuredHeight.coerceAtLeast(1)
        val scale = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) 1f
            else minOf(1f, MeasureSpec.getSize(heightMeasureSpec) * .49f / height)
        getChildAt(0).apply {
            // Setting pivotY makes both axes explicit. Scale about the measured center.
            pivotX = measuredWidth / 2f
            pivotY = 0f
            scaleX = scale
            scaleY = scale
        }
        setMeasuredDimension(measuredWidth, (height * scale).roundToInt())
    }
}
