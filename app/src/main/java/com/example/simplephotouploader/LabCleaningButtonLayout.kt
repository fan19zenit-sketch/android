package com.example.simplephotouploader

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

/** Keeps the shutter centered and gives long side labels a separate row when they need it. */
internal class LabCleaningButtonLayout(context: Context, attrs: AttributeSet?) : ViewGroup(context, attrs) {
    private val gap = context.photoDp(8)
    private val startSlot get() = getChildAt(0)
    private val centerSlot get() = getChildAt(1)
    private val endSlot get() = getChildAt(2)
    private var stackSideActions = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val heightSpec = getChildMeasureSpec(heightMeasureSpec, 0, LayoutParams.WRAP_CONTENT)
        fun measureSlot(slot: View, available: Int) {
            slot.measure(MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST), heightSpec)
        }

        measureSlot(centerSlot, width)
        measureSlot(startSlot, width)
        measureSlot(endSlot, width)
        val sideWidth = ((width - centerSlot.measuredWidth) / 2 - gap).coerceAtLeast(0)
        stackSideActions = maxOf(startSlot.measuredWidth, endSlot.measuredWidth) > sideWidth

        val sideRowWidth = (width - gap).coerceAtLeast(0)
        if (stackSideActions && startSlot.measuredWidth + endSlot.measuredWidth > sideRowWidth) {
            val startWidth = maxOf(sideRowWidth / 2, sideRowWidth - endSlot.measuredWidth)
            measureSlot(startSlot, startWidth)
            measureSlot(endSlot, sideRowWidth - startSlot.measuredWidth)
        }

        val sideHeight = maxOf(startSlot.measuredHeight, endSlot.measuredHeight)
        val height = if (stackSideActions) centerSlot.measuredHeight + gap + sideHeight
            else maxOf(centerSlot.measuredHeight, sideHeight)
        setMeasuredDimension(width, resolveSize(maxOf(suggestedMinimumHeight, height), heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val centerTop = if (stackSideActions) 0 else (height - centerSlot.measuredHeight) / 2
        centerSlot.place((width - centerSlot.measuredWidth) / 2, centerTop)

        val sideTop = if (stackSideActions) centerSlot.measuredHeight + gap else 0
        val sideHeight = height - sideTop
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        startSlot.place(if (rtl) width - startSlot.measuredWidth else 0,
            sideTop + (sideHeight - startSlot.measuredHeight) / 2)
        endSlot.place(if (rtl) 0 else width - endSlot.measuredWidth,
            sideTop + (sideHeight - endSlot.measuredHeight) / 2)
    }

    private fun View.place(left: Int, top: Int) {
        layout(left, top, left + measuredWidth, top + measuredHeight)
    }
}
