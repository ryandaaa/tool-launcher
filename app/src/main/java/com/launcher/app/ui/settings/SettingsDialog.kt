package com.launcher.app.ui.settings

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.launcher.app.BuildConfig
import com.launcher.app.data.prefs.FontScalePreset
import com.launcher.app.data.prefs.LauncherUserPreferences
import com.launcher.app.system.InstalledApp
import com.launcher.app.ui.LauncherFonts
import com.launcher.app.ui.dp

object SettingsDialog {

    fun show(
        context: Context,
        fonts: LauncherFonts,
        preferences: LauncherUserPreferences,
        isNotificationConnected: Boolean,
        vipCount: Int,
        hiddenApps: List<InstalledApp>,
        onSetShowIcons: (Boolean) -> Unit,
        onSetFontScale: (FontScalePreset) -> Unit,
        onSetAutoFocusKeyboard: (Boolean) -> Unit,
        onOpenAllApps: () -> Unit,
        onUnhideApp: (String) -> Unit,
        onOpenCommands: () -> Unit,
        onOpenNotificationAccess: () -> Unit,
        onOpenFilterRules: () -> Unit,
        onExportBackup: () -> Unit,
        onImportBackup: () -> Unit,
        onOpenHomeSettings: () -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        dialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        val scroll = ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(22), context.dp(20), context.dp(22), context.dp(28))
        }

        fun sectionHeader(title: String) = TextView(context).apply {
            text = title
            typeface = fonts.bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, context.dp(14), 0, context.dp(6))
        }

        fun actionButton(label: String, onClick: () -> Unit) = Button(context).apply {
            text = label
            typeface = fonts.semiBold
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = context.dp(6)
            }
            setOnClickListener {
                dialog.dismiss()
                onClick()
            }
        }

        root.addView(TextView(context).apply {
            text = "Pengaturan Launcher"
            typeface = fonts.bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        })

        root.addView(sectionHeader("Home & Tampilan"))
        root.addView(MaterialSwitch(context).apply {
            text = "Tampilkan ikon aplikasi di Home"
            typeface = fonts.medium
            isChecked = preferences.showAppIconsOnHome
            setOnCheckedChangeListener { _, checked -> onSetShowIcons(checked) }
        })

        val fontGroup = RadioGroup(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, context.dp(6), 0, context.dp(6))
        }
        FontScalePreset.entries.forEach { preset ->
            val rb = RadioButton(context).apply {
                text = preset.label
                typeface = fonts.medium
                isChecked = preferences.fontScalePreset == preset
                setPadding(0, 0, context.dp(14), 0)
                setOnClickListener { onSetFontScale(preset) }
            }
            fontGroup.addView(rb)
        }
        root.addView(fontGroup)
        root.addView(actionButton("Kelola Aplikasi VIP ($vipCount/8)", onOpenAllApps))
        root.addView(actionButton("Aplikasi Tersembunyi (${hiddenApps.size})") {
            showHiddenAppsDialog(context, fonts, hiddenApps, onUnhideApp)
        })

        root.addView(sectionHeader("Quick Terminal"))
        root.addView(MaterialSwitch(context).apply {
            text = "Auto-fokus keyboard saat geser ke Terminal"
            typeface = fonts.medium
            isChecked = preferences.autoFocusTerminalKeyboard
            setOnCheckedChangeListener { _, checked -> onSetAutoFocusKeyboard(checked) }
        })
        root.addView(actionButton("Kelola Custom Commands", onOpenCommands))

        root.addView(sectionHeader("Notifikasi"))
        root.addView(TextView(context).apply {
            text = "Status Notification Access: " + if (isNotificationConnected) "Connected" else "Permission Needed"
            typeface = fonts.regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        })
        root.addView(actionButton("Buka Pengaturan Akses Notifikasi", onOpenNotificationAccess))
        root.addView(actionButton("Kelola Aturan Filter Notifikasi", onOpenFilterRules))

        root.addView(sectionHeader("Backup & Sistem"))
        root.addView(actionButton("Ekspor Backup JSON", onExportBackup))
        root.addView(actionButton("Impor Backup JSON", onImportBackup))
        root.addView(actionButton("Jadikan Default Home Launcher", onOpenHomeSettings))

        root.addView(TextView(context).apply {
            text = "Tool Launcher v${BuildConfig.VERSION_NAME} (1:1 Native Engine)"
            typeface = fonts.regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, context.dp(16), 0, 0)
        })

        scroll.addView(root)
        dialog.setContentView(scroll)
        dialog.show()
    }

    private fun showHiddenAppsDialog(
        context: Context,
        fonts: LauncherFonts,
        hiddenApps: List<InstalledApp>,
        onUnhideApp: (String) -> Unit
    ) {
        if (hiddenApps.isEmpty()) {
            MaterialAlertDialogBuilder(context)
                .setTitle("Aplikasi Tersembunyi")
                .setMessage("Belum ada aplikasi yang disembunyikan. Tekan lama aplikasi di All Apps lalu pilih Sembunyikan Aplikasi.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        val scroll = ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(20), context.dp(12), context.dp(20), context.dp(8))
        }
        val dlg = MaterialAlertDialogBuilder(context)
            .setTitle("Aplikasi Tersembunyi (${hiddenApps.size})")
            .setView(scroll)
            .setNegativeButton("Tutup", null)
            .create()

        hiddenApps.forEach { app ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(6), 0, context.dp(6))
            }
            val tv = TextView(context).apply {
                text = app.label
                typeface = fonts.medium
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val btn = Button(context).apply {
                text = "Tampilkan"
                isAllCaps = false
                setOnClickListener {
                    onUnhideApp(app.packageName)
                    dlg.dismiss()
                }
            }
            row.addView(tv)
            row.addView(btn)
            root.addView(row)
        }
        scroll.addView(root)
        dlg.show()
    }
}
