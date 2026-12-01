package com.launcher.app.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.annotation.ColorInt
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.launcher.app.R

class LauncherFonts(context: Context) {
    val regular: Typeface = ResourcesCompat.getFont(context, R.font.onest_regular) ?: Typeface.SANS_SERIF
    val medium: Typeface = ResourcesCompat.getFont(context, R.font.onest_medium) ?: Typeface.SANS_SERIF
    val semiBold: Typeface = ResourcesCompat.getFont(context, R.font.onest_semibold) ?: Typeface.DEFAULT_BOLD
    val bold: Typeface = ResourcesCompat.getFont(context, R.font.onest_bold) ?: Typeface.DEFAULT_BOLD
    val monoBold: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
}

fun Context.dp(value: Float): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

fun Context.dp(value: Int): Int = dp(value.toFloat())

fun View.applyBorderlessRipple() {
    val outValue = TypedValue()
    context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true)
    setBackgroundResource(outValue.resourceId)
}

fun View.applySelectableRipple() {
    val outValue = TypedValue()
    context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
    setBackgroundResource(outValue.resourceId)
}

@ColorInt
fun Int.withAlpha(fraction: Float): Int =
    ColorUtils.setAlphaComponent(this, (fraction.coerceIn(0f, 1f) * 255).toInt())

fun View.showKeyboard() {
    requestFocus()
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
}

fun View.hideKeyboard() {
    clearFocus()
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    imm?.hideSoftInputFromWindow(windowToken, 0)
}
