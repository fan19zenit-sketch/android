package com.example.simplephotouploader

import android.content.Context
import android.text.TextPaint
import android.util.AttributeSet
import android.util.TypedValue
import androidx.appcompat.widget.AppCompatTextView

/** Keeps the longest word readable on compact cameras with a large system font. */
internal class LabCleaningTitleView(context: Context, attrs: AttributeSet?) : AppCompatTextView(context, attrs) {
    private val preferredSize = textSize
    private val measuringPaint = TextPaint()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val layoutLimit = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED)
            Int.MAX_VALUE else MeasureSpec.getSize(widthMeasureSpec)
        val widthLimit = minOf(layoutLimit, maxWidth)
        val available = widthLimit - compoundPaddingLeft - compoundPaddingRight - context.photoDp(2)

        measuringPaint.set(paint)
        measuringPaint.textSize = preferredSize
        val widestWord = text.toString().splitToSequence(' ', '\n').maxOf { measuringPaint.measureText(it) }
        val fittedSize = if (available > 0 && widestWord > available)
            preferredSize * (available / widestWord) else preferredSize
        if (textSize != fittedSize) setTextSize(TypedValue.COMPLEX_UNIT_PX, fittedSize)

        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
