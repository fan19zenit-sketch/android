package com.example.simplephotouploader

import android.content.Context
import android.util.AttributeSet
import android.view.View.MeasureSpec
import android.widget.LinearLayout

internal fun <T> cameraAuthorRows(items: List<T>): List<List<T>> {
    if (items.isEmpty()) return emptyList()
    val rows = ((items.size + 2) / 3).coerceIn(1, 3)
    val shortSize = items.size / rows
    val extra = items.size % rows
    return List(rows) { index ->
        val start = index * shortSize + minOf(index, extra)
        items.subList(start, start + shortSize + if (index < extra) 1 else 0)
    }
}

/** Measure wrapped names first, then stretch tiles to the tallest name in each row. */
class CameraAuthorRow(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (orientation != HORIZONTAL) return
        val tiles = (0 until childCount).mapNotNull { getChildAt(it) as? LinearLayout }
        val tallest = tiles.maxOfOrNull { it.measuredHeight } ?: return
        for (tile in tiles) if (tile.measuredHeight < tallest) {
            tile.measure(MeasureSpec.makeMeasureSpec(tile.measuredWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(tallest, MeasureSpec.EXACTLY))
        }
    }
}
