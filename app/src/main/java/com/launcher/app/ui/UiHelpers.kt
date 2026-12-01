package com.launcher.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.annotation.ColorInt
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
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
    if (outValue.resourceId != 0) setBackgroundResource(outValue.resourceId)
}

fun View.applySelectableRipple() {
    val outValue = TypedValue()
    context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
    if (outValue.resourceId != 0) setBackgroundResource(outValue.resourceId)
}

@ColorInt
fun Int.withAlpha(fraction: Float): Int =
    ColorUtils.setAlphaComponent(this, (fraction.coerceIn(0f, 1f) * 255).toInt())

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun View.showKeyboard() {
    requestFocus()
    val act = context.findActivity()
    if (act != null) {
        WindowCompat.getInsetsController(act.window, this).show(WindowInsetsCompat.Type.ime())
    } else {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }
}

fun View.hideKeyboard() {
    clearFocus()
    val act = context.findActivity()
    if (act != null) {
        WindowCompat.getInsetsController(act.window, this).hide(WindowInsetsCompat.Type.ime())
    } else {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(windowToken, 0)
    }
}
