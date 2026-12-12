package com.example.simplephotouploader

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat

internal fun Context.createPhotoConfirmation(@StringRes title: Int, onConfirm: () -> Unit): AlertDialog {
    val body = LayoutInflater.from(this).inflate(R.layout.lab_cleaning_entry_sheet, null)
    body.findViewById<TextView>(R.id.labCleaningEntryTitle).apply {
        setText(title)
        if (BuildConfig.FLAVOR == "clean") {
            sushiFont(R.attr.sushiHeadingFont)
            textSize = 20f
        }
        ViewCompat.setAccessibilityHeading(this, true)
    }
    val dialog = AlertDialog.Builder(this).setView(body).create()
    val cancel = body.findViewById<Button>(R.id.labCleaningEntryCancel).apply {
        stylePhotoButton()
        minimumHeight = photoDp(54)
        setPaddingRelative(photoDp(6), paddingTop, photoDp(6), paddingBottom)
        setOnClickListener { dialog.cancel() }
    }
    val confirm = body.findViewById<Button>(R.id.labCleaningEntryConfirm).apply {
        setText(R.string.lab_cleaning_entry_start)
        stylePhotoButton(primary = true)
        minimumHeight = photoDp(54)
        setPaddingRelative(photoDp(6), paddingTop, photoDp(6), paddingBottom)
        setOnClickListener {
            dialog.dismiss()
            onConfirm()
        }
    }
    (cancel.parent as View).fitPhotoActionLabels(cancel, confirm)
    return dialog
}

internal fun View.fitPhotoActionLabels(first: Button, second: Button) {
    val actions = listOf(first, second)
    val preferredSize = first.textSize
    val measuringPaint = TextPaint()
    addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
        if (right - left != oldRight - oldLeft) {
            val fittedSize = actions.minOf { button ->
                val available = button.width - button.compoundPaddingLeft - button.compoundPaddingRight - context.photoDp(2)
                measuringPaint.set(button.paint)
                measuringPaint.textSize = preferredSize
                val captionWidth = measuringPaint.measureText(button.text.toString())
                if (available > 0 && captionWidth > available) preferredSize * (available / captionWidth)
                else preferredSize
            }
            for (button in actions) {
                if (button.textSize != fittedSize) button.setTextSize(TypedValue.COMPLEX_UNIT_PX, fittedSize)
            }
        }
    }
}

internal fun AlertDialog.showCenteredPhotoDialog(): AlertDialog {
    val width = (context.resources.configuration.screenWidthDp - 32).coerceIn(1, 520)
    window?.apply {
        setGravity(Gravity.CENTER)
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        setBackgroundDrawable(if (BuildConfig.FLAVOR == "clean") context.kitCard() else GradientDrawable().apply {
            cornerRadius = context.photoDp(24).toFloat()
            setColor(context.getColor(R.color.photo_panel))
        })
    }
    show()
    window?.setLayout(context.photoDp(width), WindowManager.LayoutParams.WRAP_CONTENT)
    getButton(AlertDialog.BUTTON_NEGATIVE)?.takeIf { it.visibility == View.VISIBLE }?.stylePhotoButton()
    getButton(AlertDialog.BUTTON_POSITIVE)?.takeIf { it.visibility == View.VISIBLE }?.stylePhotoButton(primary = true)
    return this
}
