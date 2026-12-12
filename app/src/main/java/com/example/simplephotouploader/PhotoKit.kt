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

// The pressed face moves inside the same hit area. No animation or layout pass is required.
internal fun Context.kitButton(primary: Boolean, choice: Int = android.R.attr.state_selected): RippleDrawable {
    fun surface(vararg stops: Int) = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, stops).apply {
        cornerRadius = photoDp(14).toFloat()
    }
    fun plain(color: Int) = surface(getColor(color), getColor(color))
    fun face(pressed: Boolean, highlighted: Boolean) = when {
        primary -> surface(0xFFFFA6CF.toInt(), 0xFFFF91C0.toInt(), 0xFFFB7AB5.toInt(), 0xFFF773AD.toInt())
            .apply { setStroke(photoDp(1), 0x66FFFFFF) }
        highlighted -> plain(R.color.photo_selected).apply { setStroke(photoDp(2), getColor(R.color.kit_focus)) }
        else -> surface(getColor(R.color.kit_card_top), getColor(R.color.kit_card_bottom))
            .apply { setStroke(photoDp(1), getColor(if (pressed) R.color.kit_focus else R.color.kit_edge)) }
    }
    fun raised(pressed: Boolean, highlighted: Boolean = false) =
        LayerDrawable(arrayOf(plain(if (primary) R.color.kit_pink_edge else R.color.kit_shadow),
            face(pressed, highlighted))).apply {
            val depth = photoDp(if (primary) 3 else 2)
            setLayerInset(0, 0, depth, 0, 0)
            setLayerInset(1, 0, if (pressed) depth else 0, 0, if (pressed) 0 else depth)
        }
    val states = StateListDrawable().apply {
        addState(intArrayOf(-android.R.attr.state_enabled), plain(R.color.photo_tile))
        if (!primary) {
            addState(intArrayOf(choice, android.R.attr.state_pressed), raised(true, true))
            addState(intArrayOf(choice), raised(false, true))
            addState(intArrayOf(android.R.attr.state_focused), raised(false, true))
        }
        addState(intArrayOf(android.R.attr.state_pressed), raised(true))
        addState(intArrayOf(), raised(false))
    }
    return RippleDrawable(ColorStateList.valueOf(0x28000000), states, null)
}
