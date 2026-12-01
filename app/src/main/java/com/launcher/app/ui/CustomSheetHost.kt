package com.launcher.app.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.launcher.app.R
import com.launcher.app.system.AdaptivePalette

data class SheetActionItem(
    val label: String,
    val subtitle: String? = null,
    val isAccent: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Custom 120Hz In-Window Modal, Action Menu, & Selector Host.
 * Zero separate Dialog windows, zero PopupMenu, zero dots, zero side borders, zero AI slop.
 */
class CustomSheetHost(
    context: Context,
    private val fonts: LauncherFonts
) : FrameLayout(context) {

    private var palette: AdaptivePalette = AdaptivePalette.DefaultDark
    private var bottomInsetPx = 0

    private val scrimView: View
    private val sheetCard: LinearLayout
    private val headerTitle: TextView
    private val headerSubtitle: TextView
    private val closeBtn: ImageButton
    private val headerDivider: View
    private val bodyContainer: LinearLayout

    val isSheetOpen: Boolean
        get() = visibility == VISIBLE

    init {
        visibility = GONE
        isClickable = true
        isFocusable = true
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)

        // Subtle tap-outside backdrop (same Window, zero SurfaceFlinger extra window)
        scrimView = View(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            setBackgroundColor(Color.argb(120, 0, 0, 0))
            setOnClickListener { dismiss() }
        }
        addView(scrimView)

        sheetCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
            setPadding(context.dp(22), context.dp(18), context.dp(22), context.dp(22))
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, context.dp(12))
        }
        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerTitle = TextView(context).apply {
            typeface = fonts.bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18.5f)
        }
        headerSubtitle = TextView(context).apply {
            typeface = fonts.regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            visibility = GONE
        }
        titleCol.addView(headerTitle)
        titleCol.addView(headerSubtitle)

        closeBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            applyBorderlessRipple()
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LinearLayout.LayoutParams(context.dp(34), context.dp(34))
            setOnClickListener { dismiss() }
        }
        headerRow.addView(titleCol)
        headerRow.addView(closeBtn)
        sheetCard.addView(headerRow)

        headerDivider = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dp(1))
        }
        sheetCard.addView(headerDivider)

        bodyContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, context.dp(6), 0, context.dp(4))
        }
        val scroll = ScrollView(context).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            addView(bodyContainer)
        }
        sheetCard.addView(scroll)
        addView(sheetCard)

        applyTheme(palette)
    }

    fun applyBottomInset(bottomPx: Int) {
        bottomInsetPx = bottomPx
        sheetCard.setPadding(context.dp(22), context.dp(18), context.dp(22), bottomPx + context.dp(20))
    }

    fun applyTheme(newPalette: AdaptivePalette) {
        palette = newPalette
        sheetCard.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            val r = context.dp(22).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setColor(palette.solidSurfaceColor)
        }
        headerTitle.setTextColor(palette.onSurfacePrimary)
        headerSubtitle.setTextColor(palette.onSurfaceSecondary)
        closeBtn.setColorFilter(palette.onSurfaceSecondary)
        headerDivider.setBackgroundColor(palette.hairlineColor)
    }

    fun showActionSheet(
        title: String,
        subtitle: String? = null,
        items: List<SheetActionItem>
    ) {
        showCustomSheet(title, subtitle) { container ->
            items.forEachIndexed { idx, item ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, context.dp(13), 0, context.dp(13))
                    applySelectableRipple()
                    setOnClickListener {
                        dismiss()
                        item.onClick()
                    }
                }
                row.addView(TextView(context).apply {
                    text = item.label
                    typeface = fonts.semiBold
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                    setTextColor(if (item.isAccent) palette.accentColor else palette.onSurfacePrimary)
                })
                if (!item.subtitle.isNullOrBlank()) {
                    row.addView(TextView(context).apply {
                        text = item.subtitle
                        typeface = fonts.regular
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                        setTextColor(palette.onSurfaceSecondary)
                        setPadding(0, context.dp(2), 0, 0)
                    })
                }
                container.addView(row)
                if (idx < items.lastIndex) {
                    container.addView(makeHairline())
                }
            }
        }
    }

    fun showTextInputSheet(
        title: String,
        subtitle: String? = null,
        initialText: String,
        hint: String,
        positiveLabel: String,
        neutralLabel: String? = null,
        multiLine: Boolean = false,
        onSubmit: (String) -> Unit,
        onNeutral: (() -> Unit)? = null
    ) {
        showCustomSheet(title, subtitle) { container ->
            val edit = EditText(context).apply {
                background = null
                setText(initialText)
                setSelection(initialText.length)
                this.hint = hint
                typeface = fonts.medium
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                setTextColor(palette.onSurfacePrimary)
                setHintTextColor(palette.onSurfaceSecondary.withAlpha(0.6f))
                isSingleLine = !multiLine
                if (multiLine) minLines = 3
                setPadding(0, context.dp(12), 0, context.dp(10))
            }
            container.addView(edit)
            container.addView(makeHairline())

            val btnRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, context.dp(14), 0, context.dp(4))
            }
            if (neutralLabel != null && onNeutral != null) {
                btnRow.addView(makeFlatButton(neutralLabel, isPrimary = false) {
                    edit.hideKeyboard()
                    dismiss()
                    onNeutral()
                }.apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = context.dp(10)
                })
            }
            btnRow.addView(makeFlatButton(positiveLabel, isPrimary = true) {
                edit.hideKeyboard()
                val result = edit.text.toString().trim()
                dismiss()
                onSubmit(result)
            })
            container.addView(btnRow)
        }
    }

    fun showCustomSheet(
        title: String,
        subtitle: String? = null,
        builder: (LinearLayout) -> Unit
    ) {
        headerTitle.text = title
        if (subtitle.isNullOrBlank()) {
            headerSubtitle.visibility = GONE
        } else {
            headerSubtitle.text = subtitle
            headerSubtitle.visibility = VISIBLE
        }
        bodyContainer.removeAllViews()
        builder(bodyContainer)

        visibility = VISIBLE
        scrimView.alpha = 0f
        sheetCard.translationY = context.dp(120).toFloat()
        sheetCard.alpha = 0f
        sheetCard.setLayerType(LAYER_TYPE_HARDWARE, null)

        scrimView.animate().alpha(1f).setDuration(110L).start()
        sheetCard.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(120L)
            .setInterpolator(DecelerateInterpolator(1.5f))
            .withEndAction { sheetCard.setLayerType(LAYER_TYPE_NONE, null) }
            .start()
    }

    fun dismiss() {
        if (visibility != VISIBLE) return
        sheetCard.setLayerType(LAYER_TYPE_HARDWARE, null)
        scrimView.animate().alpha(0f).setDuration(100L).start()
        sheetCard.animate()
            .translationY(context.dp(100).toFloat())
            .alpha(0f)
            .setDuration(100L)
            .withEndAction {
                visibility = GONE
                sheetCard.setLayerType(LAYER_TYPE_NONE, null)
            }
            .start()
    }

    fun makeHairline(): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dp(1))
        setBackgroundColor(palette.hairlineColor)
    }

    fun makeFlatButton(label: String, isPrimary: Boolean, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        typeface = fonts.semiBold
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        gravity = Gravity.CENTER
        setPadding(context.dp(18), context.dp(10), context.dp(18), context.dp(10))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = context.dp(12).toFloat()
            if (isPrimary) {
                setColor(palette.onSurfacePrimary)
            } else {
                setColor(palette.onSurfacePrimary.withAlpha(0.10f))
            }
        }
        setTextColor(if (isPrimary) palette.solidSurfaceColor else palette.onSurfacePrimary)
        setOnClickListener { onClick() }
    }

    /** Custom flat toggle row (no stock Android Switch, no dots, no side borders). */
    fun makeToggleRow(
        label: String,
        subtitle: String? = null,
        initialValue: Boolean,
        onChanged: (Boolean) -> Unit
    ): LinearLayout {
        var checked = initialValue
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, context.dp(12), 0, context.dp(12))
            applySelectableRipple()
        }
        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(context).apply {
            text = label
            typeface = fonts.semiBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(palette.onSurfacePrimary)
        })
        if (!subtitle.isNullOrBlank()) {
            textCol.addView(TextView(context).apply {
                text = subtitle
                typeface = fonts.regular
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.onSurfaceSecondary)
            })
        }
        val statePill = TextView(context).apply {
            typeface = fonts.bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(context.dp(12), context.dp(6), context.dp(12), context.dp(6))
        }
        fun renderPill() {
            statePill.text = if (checked) "AKTIF" else "MATI"
            statePill.setTextColor(if (checked) palette.solidSurfaceColor else palette.onSurfaceSecondary)
            statePill.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = context.dp(10).toFloat()
                setColor(if (checked) palette.onSurfacePrimary else palette.onSurfacePrimary.withAlpha(0.10f))
            }
        }
        renderPill()
        row.setOnClickListener {
            checked = !checked
            renderPill()
            onChanged(checked)
        }
        row.addView(textCol)
        row.addView(statePill)
        return row
    }

    /** Custom flat segment selector (replaces stock RadioGroup/Spinner, no dots, no side borders). */
    fun makeSegmentSelector(
        options: List<String>,
        selectedIndex: Int,
        onSelected: (Int) -> Unit
    ): LinearLayout {
        var activeIdx = selectedIndex
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = context.dp(6)
                bottomMargin = context.dp(8)
            }
        }
        val buttons = mutableListOf<TextView>()
        fun renderAll() {
            buttons.forEachIndexed { idx, tv ->
                val active = idx == activeIdx
                tv.setTextColor(if (active) palette.solidSurfaceColor else palette.onSurfaceSecondary)
                tv.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = context.dp(10).toFloat()
                    setColor(if (active) palette.onSurfacePrimary else palette.onSurfacePrimary.withAlpha(0.08f))
                }
            }
        }
        options.forEachIndexed { idx, label ->
            val tv = TextView(context).apply {
                text = label
                typeface = fonts.semiBold
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
                setPadding(context.dp(8), context.dp(9), context.dp(8), context.dp(9))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < options.lastIndex) marginEnd = context.dp(6)
                }
                setOnClickListener {
                    activeIdx = idx
                    renderAll()
                    onSelected(idx)
                }
            }
            buttons.add(tv)
            bar.addView(tv)
        }
        renderAll()
        return bar
    }
}
