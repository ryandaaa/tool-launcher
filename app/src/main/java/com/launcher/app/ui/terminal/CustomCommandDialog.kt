package com.launcher.app.ui.terminal

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.launcher.app.R
import com.launcher.app.domain.TerminalCommand
import com.launcher.app.system.AdaptivePalette
import com.launcher.app.ui.CustomSheetHost
import com.launcher.app.ui.LauncherFonts
import com.launcher.app.ui.applyBorderlessRipple
import com.launcher.app.ui.dp
import com.launcher.app.ui.hideKeyboard
import com.launcher.app.ui.withAlpha

/**
 * Custom zero-slop in-window sheet for Custom Terminal Commands (replaces MaterialAlertDialogBuilder).
 */
object CustomCommandDialog {

    fun show(
        context: Context,
        sheetHost: CustomSheetHost,
        fonts: LauncherFonts,
        palette: AdaptivePalette,
        commands: List<TerminalCommand>,
        onSave: (prefix: String, label: String, urlTemplate: String, isPinned: Boolean) -> Unit,
        onTogglePinned: (TerminalCommand) -> Unit,
        onDelete: (TerminalCommand) -> Unit
    ) {
        var isPinned = true

        sheetHost.showCustomSheet(
            title = "Custom Command",
            subtitle = "Gunakan placeholder {query} di URL"
        ) { container ->
            fun inputField(hint: String) = EditText(context).apply {
                background = null
                this.hint = hint
                typeface = fonts.medium
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(palette.onSurfacePrimary)
                setHintTextColor(palette.onSurfaceSecondary.withAlpha(0.6f))
                isSingleLine = true
                setPadding(0, context.dp(10), 0, context.dp(8))
            }

            val prefixInput = inputField("Prefix (mis. gh, dict, shop)")
            val labelInput = inputField("Label (mis. GitHub Search)")
            val templateInput = inputField("URL Template (wajib ada {query})")

            container.addView(prefixInput)
            container.addView(sheetHost.makeHairline())
            container.addView(labelInput)
            container.addView(sheetHost.makeHairline())
            container.addView(templateInput)
            container.addView(sheetHost.makeHairline())

            container.addView(sheetHost.makeToggleRow(
                label = "Sematkan di baris shortcut",
                initialValue = isPinned,
                onChanged = { isPinned = it }
            ))

            val addRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, context.dp(6), 0, context.dp(12))
            }
            addRow.addView(sheetHost.makeFlatButton("Simpan Baru", isPrimary = true) {
                prefixInput.hideKeyboard()
                val p = prefixInput.text.toString().trim().lowercase()
                val l = labelInput.text.toString().trim()
                val t = templateInput.text.toString().trim()
                if (p.isNotEmpty() && l.isNotEmpty() && t.isNotEmpty()) {
                    sheetHost.dismiss()
                    onSave(p, l, t, isPinned)
                }
            })
            container.addView(addRow)
            container.addView(sheetHost.makeHairline())

            commands.forEachIndexed { idx, cmd ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, context.dp(8), 0, context.dp(8))
                }
                val col = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                col.addView(TextView(context).apply {
                    text = "${cmd.prefix} · ${cmd.label}"
                    typeface = fonts.semiBold
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    setTextColor(palette.onSurfacePrimary)
                })
                col.addView(TextView(context).apply {
                    text = if (cmd.isPinnedChip) "Disematkan di shortcut" else "Tidak disematkan"
                    typeface = fonts.regular
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(palette.onSurfaceSecondary)
                })
                val pinBtn = sheetHost.makeFlatButton(
                    label = if (cmd.isPinnedChip) "Lepas" else "Pin",
                    isPrimary = false
                ) {
                    sheetHost.dismiss()
                    onTogglePinned(cmd)
                }
                val delBtn = ImageButton(context).apply {
                    setImageResource(R.drawable.ic_delete)
                    setColorFilter(palette.onSurfaceSecondary)
                    applyBorderlessRipple()
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    layoutParams = LinearLayout.LayoutParams(context.dp(36), context.dp(36)).apply {
                        marginStart = context.dp(6)
                    }
                    setOnClickListener {
                        sheetHost.dismiss()
                        onDelete(cmd)
                    }
                }
                row.addView(col)
                row.addView(pinBtn)
                row.addView(delBtn)
                container.addView(row)
                if (idx < commands.lastIndex) container.addView(sheetHost.makeHairline())
            }
        }
    }
}
