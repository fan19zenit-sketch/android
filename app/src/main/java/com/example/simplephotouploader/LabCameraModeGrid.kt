package com.example.simplephotouploader

import android.graphics.drawable.InsetDrawable
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import android.widget.Space
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.children

private const val MODE_LABEL_SP = 14f
private const val MODE_CELL_GAP_DP = 6
private const val MODE_LABEL_PADDING_DP = 4

private val resizeModeLabels = View.OnLayoutChangeListener { view, left, _, right, _, oldLeft, _, oldRight, _ ->
    if (right - left != oldRight - oldLeft) {
        (view as LinearLayout).fitModeLabels(right - left)
    }
}

internal fun LinearLayout.renderLabReportModes(
    options: Collection<LabReportMode>,
    selected: LabReportMode,
    onSelect: (LabReportMode) -> Unit,
) {
    val topModes = listOf(LabReportMode.CLEANING, LabReportMode.PURCHASE)
        .map { it.takeIf { mode -> mode in options } } + listOf(null)
    val captureModes = listOf(LabReportMode.PRODUCT, LabReportMode.WASTE, LabReportMode.PREPARATION)
        .map { it.takeIf { mode -> mode in options } }
    findViewById<LinearLayout>(R.id.labReportTopRow).apply {
        visibility = if (topModes.all { it == null }) View.GONE else View.VISIBLE
        populateModeRow(topModes, selected, onSelect)
    }
    findViewById<LinearLayout>(R.id.labReportCaptureRow).populateModeRow(captureModes, selected, onSelect)
    fitModeLabels(width)
    removeOnLayoutChangeListener(resizeModeLabels)
    addOnLayoutChangeListener(resizeModeLabels)
}

private fun LinearLayout.fitModeLabels(width: Int) {
    val rows = children.filterIsInstance<LinearLayout>().filter { it.childCount > 0 }.toList()
    if (width <= 0 || rows.isEmpty()) return
    val gap = context.photoDp(MODE_CELL_GAP_DP)
    val labelPadding = context.photoDp(MODE_LABEL_PADDING_DP) * 2
    val available = rows.minOf { row -> (width - (row.childCount - 1) * gap) / row.childCount } - labelPadding
    val buttons = rows.flatMap { it.children.filterIsInstance<AppCompatButton>().toList() }
    if (available <= 1 || buttons.isEmpty()) return
    val regularSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, MODE_LABEL_SP, resources.displayMetrics)
    val measuringPaint = TextPaint()
    val widest = buttons.maxOf { button ->
        measuringPaint.set(button.paint)
        measuringPaint.textSize = regularSize
        measuringPaint.measureText(button.text.toString())
    }
    val fittedSize = if (widest <= available - 1) regularSize else regularSize * (available - 1) / widest
    for (button in buttons) {
        if (button.textSize != fittedSize) button.setTextSize(TypedValue.COMPLEX_UNIT_PX, fittedSize)
    }
}

private fun LinearLayout.populateModeRow(
    slots: List<LabReportMode?>,
    selected: LabReportMode,
    onSelect: (LabReportMode) -> Unit,
) {
    removeAllViews()
    slots.forEachIndexed { index, mode ->
        val slot = if (mode == null) {
            Space(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        } else {
            AppCompatButton(context).apply {
                stylePhotoButton()
                text = mode.label
                textSize = MODE_LABEL_SP
                maxLines = 1
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.lab_report_mode_background)
                val extraInset = context.photoDp(3)
                background = InsetDrawable(background, 0, extraInset, 0, extraInset)
                val labelPadding = context.photoDp(MODE_LABEL_PADDING_DP)
                setPadding(labelPadding, context.photoDp(8), labelPadding, context.photoDp(8))
                isSelected = mode == selected
                setOnClickListener { onSelect(mode) }
            }
        }
        addView(slot, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
            if (index > 0) marginStart = context.photoDp(MODE_CELL_GAP_DP)
        })
    }
}
