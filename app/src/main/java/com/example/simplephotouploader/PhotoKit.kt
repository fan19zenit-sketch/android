package com.example.simplephotouploader

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import androidx.appcompat.app.AppCompatDelegate

private const val THEME_PREFS = "photo_appearance"
private val themes = listOf(
    AppCompatDelegate.MODE_NIGHT_YES to "Тёмная",
    AppCompatDelegate.MODE_NIGHT_NO to "Светлая",
    AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM to "Как на телефоне"
)

internal fun Context.photoTheme() =
    getSharedPreferences(THEME_PREFS, Context.MODE_PRIVATE).getInt("mode", AppCompatDelegate.MODE_NIGHT_YES)

internal fun Context.choosePhotoTheme() {
    showPhotoChoices("Оформление", themes.map { it.second }, themes.indexOfFirst { it.first == photoTheme() }) {
        val mode = themes[it].first
        getSharedPreferences(THEME_PREFS, Context.MODE_PRIVATE).edit().putInt("mode", mode).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }
}

internal fun Context.kitCard() = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(getColor(R.color.kit_card_top), getColor(R.color.kit_card_bottom))).apply {
    cornerRadius = photoDp(22).toFloat()
    setStroke(photoDp(1), getColor(R.color.photo_line))
}

// Kit 4.1. Draw depth and key travel inside the original bounds, even for checked radio buttons.
internal fun Context.kitButton(primary: Boolean, choice: Int = android.R.attr.state_selected): RippleDrawable {
    val depth = photoDp(if (primary) 3 else 2)
    val line = photoDp(1)
    fun surface(vararg stops: Int) = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, stops).apply {
        cornerRadius = photoDp(14).toFloat()
    }
    fun solid(color: Int) = surface(getColor(color), getColor(color))
    fun raised(pressed: Boolean = false, selected: Boolean = false, focused: Boolean = false): LayerDrawable {
        val travel = if (pressed) photoDp(2) else 0
        val edge = when {
            focused || selected -> R.color.kit_focus
            primary -> R.color.kit_pink_stroke
            else -> R.color.kit_edge
        }
        val face = when {
            primary -> surface(0xFFFFA6CF.toInt(), 0xFFFF91C0.toInt(), 0xFFFB7AB5.toInt(), 0xFFF773AD.toInt())
            selected -> solid(R.color.photo_selected)
            else -> surface(getColor(R.color.kit_card_top), getColor(R.color.kit_card_bottom))
        }
        face.setStroke(if (selected || focused) photoDp(2) else line, getColor(edge))
        val rim = solid(if (primary) R.color.kit_pink_edge else R.color.kit_shadow)
        val inset = if (selected || focused) photoDp(2) else line
        val highlight = GradientDrawable().apply {
            cornerRadius = (photoDp(14) - inset).toFloat()
            setStroke(line, if (primary) 0x55FFFFFF else getColor(R.color.kit_sheen))
        }
        return LayerDrawable(arrayOf(rim, face, highlight)).apply {
            paddingMode = LayerDrawable.PADDING_MODE_STACK
            setLayerInset(0, 0, depth, 0, 0)
            setLayerInset(1, 0, travel, 0, depth - travel)
            setLayerInset(2, inset, travel + inset, inset, depth - travel + inset)
        }
    }
    val states = StateListDrawable().apply {
        addState(intArrayOf(-android.R.attr.state_enabled), solid(R.color.photo_tile))
        if (!primary) {
            addState(intArrayOf(choice, android.R.attr.state_pressed), raised(pressed = true, selected = true))
            addState(intArrayOf(choice), raised(selected = true))
        }
        addState(intArrayOf(android.R.attr.state_pressed), raised(pressed = true))
        addState(intArrayOf(android.R.attr.state_focused), raised(focused = true))
        addState(intArrayOf(), raised())
    }
    val ripple = if (primary) 0x2020101B else 0x22F975B1
    return RippleDrawable(ColorStateList.valueOf(ripple), states, null)
}
