package com.launcher.app.ui.terminal

import android.content.Context
import android.view.Gravity
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.launcher.app.R
import com.launcher.app.domain.TerminalCommand
import com.launcher.app.ui.dp

object CustomCommandDialog {

    fun show(
        context: Context,
        commands: List<TerminalCommand>,
        onSave: (prefix: String, label: String, urlTemplate: String, isPinned: Boolean) -> Unit,
        onTogglePinned: (TerminalCommand) -> Unit,
        onDelete: (TerminalCommand) -> Unit
    ) {
        val scroll = ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(22), context.dp(12), context.dp(22), context.dp(8))
        }

        val prefixInput = EditText(context).apply {
            hint = "Prefix (mis. gh, dict, shop)"
            isSingleLine = true
        }
        val labelInput = EditText(context).apply {
            hint = "Label (mis. GitHub Search)"
            isSingleLine = true
        }
        val templateInput = EditText(context).apply {
            hint = "URL Template wajib {query}"
            isSingleLine = true
        }
        val pinSwitch = MaterialSwitch(context).apply {
            text = "Tampilkan di baris shortcut"
            isChecked = true
            setPadding(0, context.dp(6), 0, context.dp(12))
        }

        root.addView(prefixInput)
        root.addView(labelInput)
        root.addView(templateInput)
        root.addView(pinSwitch)

        commands.forEach { cmd ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(6), 0, context.dp(6))
            }
            val tv = TextView(context).apply {
                text = "${cmd.prefix} · ${cmd.label}"
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val pinBtn = MaterialSwitch(context).apply {
                isChecked = cmd.isPinnedChip
                setOnCheckedChangeListener { _, _ -> onTogglePinned(cmd) }
            }
            val delBtn = ImageButton(context).apply {
                setImageResource(R.drawable.ic_delete)
                background = null
                setOnClickListener { onDelete(cmd) }
            }
            row.addView(tv)
            row.addView(pinBtn)
            row.addView(delBtn)
            root.addView(row)
        }

        scroll.addView(root)

        MaterialAlertDialogBuilder(context)
            .setTitle("Kelola Custom Command")
            .setView(scroll)
            .setPositiveButton("Simpan Baru") { _, _ ->
                val p = prefixInput.text.toString().trim().lowercase()
                val l = labelInput.text.toString().trim()
                val t = templateInput.text.toString().trim()
                if (p.isNotEmpty() && l.isNotEmpty() && t.isNotEmpty()) {
                    onSave(p, l, t, pinSwitch.isChecked)
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }
}
