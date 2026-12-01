package com.launcher.app.ui.notifications

import android.content.Context
import android.view.Gravity
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.launcher.app.R
import com.launcher.app.domain.NotificationFilterRule
import com.launcher.app.system.LauncherNotification
import com.launcher.app.ui.dp

object FilterRuleDialogs {

    fun showCreateFromNotification(
        context: Context,
        notification: LauncherNotification,
        onCreateRule: (packageName: String?, keyword: String?, autoDismiss: Boolean) -> Unit
    ) {
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(22), context.dp(12), context.dp(22), context.dp(8))
        }

        val pkgCheck = CheckBox(context).apply {
            text = "Cocokkan aplikasi ini (${notification.appName})"
            isChecked = true
        }
        val kwInput = EditText(context).apply {
            hint = "Kata kunci opsional (mis. Promo, Flash Sale)"
            isSingleLine = true
        }
        val autoDismissSwitch = MaterialSwitch(context).apply {
            text = "Hapus otomatis (bukan ongoing)"
            isChecked = false
            setPadding(0, context.dp(8), 0, 0)
        }

        layout.addView(pkgCheck)
        layout.addView(kwInput)
        layout.addView(autoDismissSwitch)

        MaterialAlertDialogBuilder(context)
            .setTitle("Buat Aturan Bisukan")
            .setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                val pkg = if (pkgCheck.isChecked) notification.packageName else null
                val kw = kwInput.text.toString().trim().takeIf { it.isNotEmpty() }
                if (pkg != null || kw != null) {
                    onCreateRule(pkg, kw, autoDismissSwitch.isChecked)
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    fun showManageRules(
        context: Context,
        rules: List<NotificationFilterRule>,
        onAddRule: (packageName: String?, keyword: String?, autoDismiss: Boolean) -> Unit,
        onToggleRule: (NotificationFilterRule) -> Unit,
        onDeleteRule: (NotificationFilterRule) -> Unit
    ) {
        val scroll = ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(22), context.dp(12), context.dp(22), context.dp(8))
        }

        val kwInput = EditText(context).apply {
            hint = "Kata kunci (global jika paket kosong)"
            isSingleLine = true
        }
        val pkgInput = EditText(context).apply {
            hint = "Package name opsional (mis. com.shopee.id)"
            isSingleLine = true
        }
        val autoDismissSwitch = MaterialSwitch(context).apply {
            text = "Auto-Dismiss (bukan ongoing)"
            setPadding(0, context.dp(6), 0, context.dp(12))
        }

        root.addView(kwInput)
        root.addView(pkgInput)
        root.addView(autoDismissSwitch)

        if (rules.isEmpty()) {
            root.addView(TextView(context).apply {
                text = "Belum ada aturan filter tersimpan."
                setPadding(0, context.dp(8), 0, context.dp(8))
            })
        } else {
            rules.forEach { rule ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, context.dp(6), 0, context.dp(6))
                }
                val desc = buildString {
                    if (!rule.packageName.isNullOrBlank()) append(rule.packageName)
                    if (!rule.keyword.isNullOrBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append("\"${rule.keyword}\"")
                    }
                    append(if (rule.autoDismiss) " (Auto-Dismiss)" else " (Muted)")
                }
                val tv = TextView(context).apply {
                    text = desc
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val sw = MaterialSwitch(context).apply {
                    isChecked = rule.isEnabled
                    setOnCheckedChangeListener { _, _ -> onToggleRule(rule) }
                }
                val delBtn = ImageButton(context).apply {
                    setImageResource(R.drawable.ic_delete)
                    background = null
                    setOnClickListener { onDeleteRule(rule) }
                }
                row.addView(tv)
                row.addView(sw)
                row.addView(delBtn)
                root.addView(row)
            }
        }

        scroll.addView(root)

        MaterialAlertDialogBuilder(context)
            .setTitle("Aturan Filter Notifikasi")
            .setView(scroll)
            .setPositiveButton("Tambah Aturan") { _, _ ->
                val pkg = pkgInput.text.toString().trim().takeIf { it.isNotEmpty() }
                val kw = kwInput.text.toString().trim().takeIf { it.isNotEmpty() }
                if (pkg != null || kw != null) {
                    onAddRule(pkg, kw, autoDismissSwitch.isChecked)
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }
}
