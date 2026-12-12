package com.example.simplephotouploader

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat

internal const val REPORT_FORM_INPUT_TEXT_SIZE = 19f

internal class LabReportFormView(
    context: Context,
    viewId: Int,
    title: CharSequence,
    titleSizeSp: Float = 34f,
) {
    val root = LinearLayout(context).apply {
        id = viewId
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(context.getColor(R.color.photo_background))
    }
    val fields = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.photoDp(20), context.photoDp(24), context.photoDp(20), context.photoDp(20))
        if (BuildConfig.FLAVOR == "clean") {
            background = context.kitCard()
            elevation = context.photoDp(4).toFloat()
            setPadding(context.photoDp(16), context.photoDp(18), context.photoDp(16), context.photoDp(22))
        }
        isFocusableInTouchMode = true
    }
    val footer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.photoDp(20), context.photoDp(12), context.photoDp(20), context.photoDp(16))
    }

    init {
        val width = if (context.resources.configuration.screenWidthDp > 600) context.photoDp(600) else -1
        val gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        val scroll = ScrollView(context).apply {
            clipToPadding = false
            addView(FrameLayout(context).apply {
                addView(fields, FrameLayout.LayoutParams(width, -2, gravity).apply {
                    if (BuildConfig.FLAVOR == "clean") {
                        val margin = context.photoDp(16)
                        setMargins(margin, margin, margin, margin)
                    }
                })
            }, FrameLayout.LayoutParams(-1, -2))
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        fields.addView(TextView(context).apply {
            text = title
            setTextColor(context.getColor(R.color.photo_text))
            textSize = if (BuildConfig.FLAVOR == "clean") minOf(titleSizeSp, 23f) else titleSizeSp
            sushiFont(R.attr.sushiHeadingFont)
            ViewCompat.setAccessibilityHeading(this, true)
        })
        root.addView(FrameLayout(context).apply {
            setBackgroundColor(context.getColor(R.color.photo_panel))
            addView(footer, FrameLayout.LayoutParams(width, -2, gravity))
        }, LinearLayout.LayoutParams(-1, -2))
    }

    fun addActions(back: Button, proceed: Button) {
        val context = root.context
        footer.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(back, LinearLayout.LayoutParams(0, -2, 1f))
            addView(proceed, LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginStart = context.photoDp(8)
            })
            fitPhotoActionLabels(back, proceed)
        }, LinearLayout.LayoutParams(-1, -2))
    }
}

internal fun LinearLayout.addReportFormLabel(label: CharSequence, fieldId: Int) {
    addView(TextView(context).apply {
        text = label
        labelFor = fieldId
        textSize = 16f
        sushiFont(R.attr.sushiLabelFont)
        setTextColor(context.getColor(R.color.photo_text))
    }, LinearLayout.LayoutParams(-1, -2).apply {
        topMargin = context.photoDp(18)
        bottomMargin = context.photoDp(7)
    })
}

internal fun LinearLayout.addReportFormField(fieldId: Int, label: CharSequence, limit: Int?, input: Int): EditText {
    addReportFormLabel(label, fieldId)
    return EditText(context).apply {
        id = fieldId
        val multiline = input and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        if (!multiline) setSingleLine(true)
        inputType = input
        if (multiline) {
            minLines = 3
            maxLines = 5
        }
        gravity = Gravity.START or if (multiline) Gravity.TOP else Gravity.CENTER_VERTICAL
        if (limit != null) filters = arrayOf(InputFilter.LengthFilter(limit))
        if (BuildConfig.FLAVOR == "clean" && input and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER) {
            sushiFont(R.attr.sushiNumberFont)
        }
        textSize = REPORT_FORM_INPUT_TEXT_SIZE
        setHintTextColor(context.getColor(R.color.photo_muted))
        minimumHeight = context.photoDp(60)
        setTextColor(context.getColor(R.color.photo_text))
        backgroundTintList = null
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), context.reportFormBackground(R.color.kit_focus))
            addState(intArrayOf(), context.reportFormBackground(R.color.kit_field_line))
        }
        setPadding(context.photoDp(14), context.photoDp(12), context.photoDp(14), context.photoDp(12))
    }.also { addView(it, LinearLayout.LayoutParams(-1, -2)) }
}

internal fun Context.reportFormBackground(border: Int) = GradientDrawable().apply {
    cornerRadius = photoDp(14).toFloat()
    setColor(getColor(R.color.kit_field))
    setStroke(photoDp(1), getColor(border))
}

internal fun Context.reportFormAction(label: CharSequence, primary: Boolean, action: () -> Unit) = Button(this).apply {
    text = label
    textSize = 17f
    stylePhotoButton(primary)
    if (!primary && BuildConfig.FLAVOR != "clean") {
        background = RippleDrawable(ColorStateList.valueOf(0x28F975B1), reportFormBackground(R.color.photo_action_outline), null)
    }
    minimumHeight = photoDp(56)
    setOnClickListener { action() }
}
