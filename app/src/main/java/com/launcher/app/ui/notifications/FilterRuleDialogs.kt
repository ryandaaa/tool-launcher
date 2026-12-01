package com.launcher.app.ui.notifications

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.launcher.app.R
import com.launcher.app.domain.NotificationFilterRule
import com.launcher.app.system.AdaptivePalette
import com.launcher.app.system.LauncherNotification
import com.launcher.app.ui.CustomSheetHost
import com.launcher.app.ui.LauncherFonts
import com.launcher.app.ui.applyBorderlessRipple
import com.launcher.app.ui.dp
import com.launcher.app.ui.hideKeyboard
import com.launcher.app.ui.withAlpha

/**
 * Custom zero-slop in-window sheets for Notification Filter Rules (replaces MaterialAlertDialogBuilder).
 */
object FilterRuleDialogs {

    fun showCreateFromNotification(
        context: Context,
        sheetHost: CustomSheetHost,
        fonts: LauncherFonts,
        palette: AdaptivePalette,
        notification: LauncherNotification,
        onCreateRule: (packageName: String?, keyword: String?, autoDismiss: Boolean) -> Unit
    ) {
        var matchPkg = true
        var autoDismiss = false

        sheetHost.showCustomSheet(
            title = "Buat Aturan Muted",
            subtitle = "Dari ${notification.appName}"
        ) { container ->
            container.addView(sheetHost.makeToggleRow(
                label = "Cocokkan aplikasi ini",
                subtitle = notification.packageName,
                initialValue = matchPkg,
                onChanged = { matchPkg = it }
            ))
            container.addView(sheetHost.makeHairline())

            val kwInput = EditText(context).apply {
                background = null
                hint = "Kata kunci opsional (mis. Promo, Flash Sale)"
                typeface = fonts.medium
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(palette.onSurfacePrimary)
                setHintTextColor(palette.onSurfaceSecondary.withAlpha(0.6f))
                isSingleLine = true
                setPadding(0, context.dp(12), 0, context.dp(10))
            }
            container.addView(kwInput)
            container.addView(sheetHost.makeHairline())

            container.addView(sheetHost.makeToggleRow(
                label = "Hapus otomatis (Auto-Dismiss)",
                subtitle = "Notifikasi ongoing tetap masuk tab Muted",
                initialValue = autoDismiss,
                onChanged = { autoDismiss = it }
            ))

            val btnRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, context.dp(12), 0, context.dp(4))
            }
            btnRow.addView(sheetHost.makeFlatButton("Simpan Aturan", isPrimary = true) {
                kwInput.hideKeyboard()
                val pkg = if (matchPkg) notification.packageName else null
                val kw = kwInput.text.toString().trim().takeIf { it.isNotEmpty() }
                if (pkg != null || kw != null) {
                    sheetHost.dismiss()
                    onCreateRule(pkg, kw, autoDismiss)
                }
            })
            container.addView(btnRow)
        }
    }

    fun showManageRules(
        context: Context,
        sheetHost: CustomSheetHost,
        fonts: LauncherFonts,
        palette: AdaptivePalette,
        rules: List<NotificationFilterRule>,
        onAddRule: (packageName: String?, keyword: String?, autoDismiss: Boolean) -> Unit,
        onToggleRule: (NotificationFilterRule) -> Unit,
        onDeleteRule: (NotificationFilterRule) -> Unit
    ) {
        var autoDismiss = false

        sheetHost.showCustomSheet(
            title = "Aturan Filter Notifikasi",
            subtitle = "Notifikasi cocok akan dipindah ke Muted"
        ) { container ->
            val kwInput = EditText(context).apply {
                background = null
                hint = "Kata kunci (global jika paket kosong)"
                typeface = fonts.medium
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(palette.onSurfacePrimary)
                setHintTextColor(palette.onSurfaceSecondary.withAlpha(0.6f))
                isSingleLine = true
                setPadding(0, context.dp(10), 0, context.dp(8))
            }
            val pkgInput = EditText(context).apply {
                background = null
                hint = "Package name opsional (mis. com.shopee.id)"
                typeface = fonts.medium
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(palette.onSurfacePrimary)
                setHintTextColor(palette.onSurfaceSecondary.withAlpha(0.6f))
                isSingleLine = true
                setPadding(0, context.dp(10), 0, context.dp(8))
            }

            container.addView(kwInput)
            container.addView(sheetHost.makeHairline())
            container.addView(pkgInput)
            container.addView(sheetHost.makeHairline())
            container.addView(sheetHost.makeToggleRow(
                label = "Auto-Dismiss (bukan ongoing)",
                initialValue = autoDismiss,
                onChanged = { autoDismiss = it }
            ))

            val addRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, context.dp(6), 0, context.dp(12))
            }
            addRow.addView(sheetHost.makeFlatButton("Tambah Aturan", isPrimary = true) {
                kwInput.hideKeyboard()
                val pkg = pkgInput.text.toString().trim().takeIf { it.isNotEmpty() }
                val kw = kwInput.text.toString().trim().takeIf { it.isNotEmpty() }
                if (pkg != null || kw != null) {
                    sheetHost.dismiss()
                    onAddRule(pkg, kw, autoDismiss)
                }
            })
            container.addView(addRow)
            container.addView(sheetHost.makeHairline())

            if (rules.isEmpty()) {
                container.addView(TextView(context).apply {
                    text = "Belum ada aturan filter tersimpan."
                    typeface = fonts.regular
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(palette.onSurfaceSecondary)
                    setPadding(0, context.dp(12), 0, context.dp(8))
                })
            } else {
                rules.forEachIndexed { idx, rule ->
                    val desc = buildString {
                        if (!rule.packageName.isNullOrBlank()) append(rule.packageName)
                        if (!rule.keyword.isNullOrBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append("\"${rule.keyword}\"")
                        }
                    }
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, context.dp(8), 0, context.dp(8))
                    }
                    val textCol = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    textCol.addView(TextView(context).apply {
                        text = desc
                        typeface = fonts.semiBold
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                        setTextColor(palette.onSurfacePrimary)
                    })
                    textCol.addView(TextView(context).apply {
                        text = (if (rule.autoDismiss) "Auto-Dismiss" else "Muted") +
                            if (rule.isEnabled) " · Aktif" else " · Nonaktif"
                        typeface = fonts.regular
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setTextColor(palette.onSurfaceSecondary)
                    })
                    val toggleBtn = sheetHost.makeFlatButton(
                        label = if (rule.isEnabled) "Matikan" else "Aktifkan",
                        isPrimary = false
                    ) {
                        sheetHost.dismiss()
                        onToggleRule(rule)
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
                            onDeleteRule(rule)
                        }
                    }
                    row.addView(textCol)
                    row.addView(toggleBtn)
                    row.addView(delBtn)
                    container.addView(row)
                    if (idx < rules.lastIndex) container.addView(sheetHost.makeHairline())
                }
            }
        }
    }
}
