package com.launcher.app.ui.settings

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.launcher.app.BuildConfig
import com.launcher.app.R
import com.launcher.app.data.prefs.FontScalePreset
import com.launcher.app.data.prefs.LauncherUserPreferences
import com.launcher.app.system.AdaptivePalette
import com.launcher.app.system.InstalledApp
import com.launcher.app.ui.LauncherFonts
import com.launcher.app.ui.applyBorderlessRipple
import com.launcher.app.ui.applySelectableRipple
import com.launcher.app.ui.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 120Hz In-Window Solid Settings Overlay (replaces laggy BottomSheetDialog separate Window).
 * Supports 1:1 swipe-down to close when scrolled to top.
 */
class SettingsOverlayView(
    context: Context,
    private val fonts: LauncherFonts,
    private val onSetShowIcons: (Boolean) -> Unit,
    private val onSetFontScale: (FontScalePreset) -> Unit,
    private val onSetAutoFocusKeyboard: (Boolean) -> Unit,
    private val onOpenAllApps: () -> Unit,
    private val onUnhideApp: (String) -> Unit,
    private val onOpenCommands: () -> Unit,
    private val onOpenNotificationAccess: () -> Unit,
    private val onOpenFilterRules: () -> Unit,
    private val onExportBackup: () -> Unit,
    private val onImportBackup: () -> Unit,
    private val onOpenHomeSettings: () -> Unit,
    private val onDismiss: () -> Unit
) : LinearLayout(context) {

    private var palette = AdaptivePalette.DefaultDark
    private var prefs = LauncherUserPreferences()
    private var isNotifConnected = false
    private var vipCount = 0
    private var hiddenApps: List<InstalledApp> = emptyList()

    private val touchSlop = (ViewConfiguration.get(context).scaledTouchSlop * 0.8f).roundToInt().coerceAtLeast(8)
    private val minFlingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val maxFlingVelocity = ViewConfiguration.get(context).scaledMaximumFlingVelocity
    private var velocityTracker: VelocityTracker? = null
    private var downY = 0f
    private var downX = 0f
    private var lastY = 0f
    private var draggingDown = false

    private val headerTitle: TextView
    private val closeBtn: ImageButton
    private val headerDivider: View
    private val scrollView: ScrollView
    private val contentCol: LinearLayout

    init {
        orientation = VERTICAL
        isClickable = true
        isFocusable = true
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        setPadding(context.dp(22), context.dp(14), context.dp(22), context.dp(12))

        val headerRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, context.dp(6), 0, context.dp(10))
        }
        headerTitle = TextView(context).apply {
            text = "Pengaturan"
            typeface = fonts.bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        closeBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            applyBorderlessRipple()
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LayoutParams(context.dp(36), context.dp(36))
            setOnClickListener { closeAnimated() }
        }
        headerRow.addView(headerTitle)
        headerRow.addView(closeBtn)
        addView(headerRow)

        headerDivider = View(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(1))
        }
        addView(headerDivider)

        contentCol = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(0, context.dp(8), 0, context.dp(28))
        }
        scrollView = ScrollView(context).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            addView(contentCol)
        }
        addView(scrollView)

        applyTheme(palette)
    }

    fun applySystemInsets(top: Int, bottom: Int) {
        setPadding(context.dp(22), top + context.dp(12), context.dp(22), bottom + context.dp(12))
    }

    fun applyTheme(newPalette: AdaptivePalette) {
        palette = newPalette
        setBackgroundColor(palette.solidSurfaceColor)
        headerTitle.setTextColor(palette.onSurfacePrimary)
        closeBtn.setColorFilter(palette.onSurfacePrimary)
        headerDivider.setBackgroundColor(palette.hairlineColor)
        if (visibility == VISIBLE) rebuildContent()
    }

    fun openAnimated(
        preferences: LauncherUserPreferences,
        connected: Boolean,
        vips: Int,
        hidden: List<InstalledApp>
    ) {
        prefs = preferences
        isNotifConnected = connected
        vipCount = vips
        hiddenApps = hidden
        rebuildContent()
        scrollView.scrollTo(0, 0)

        animate().cancel()
        translationY = (parent as? View)?.height?.toFloat()?.times(0.18f) ?: 180f
        alpha = 0f
        visibility = VISIBLE
        setLayerType(LAYER_TYPE_HARDWARE, null)
        animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(120L)
            .setInterpolator(DecelerateInterpolator(1.5f))
            .withEndAction { setLayerType(LAYER_TYPE_NONE, null) }
            .start()
    }

    fun closeAnimated() {
        if (visibility != VISIBLE) return
        val targetY = (parent as? View)?.height?.toFloat() ?: 1200f
        animate().cancel()
        setLayerType(LAYER_TYPE_HARDWARE, null)
        animate()
            .translationY(targetY)
            .alpha(0.6f)
            .setDuration(120L)
            .setInterpolator(DecelerateInterpolator(1.5f))
            .withEndAction {
                visibility = GONE
                translationY = 0f
                alpha = 1f
                setLayerType(LAYER_TYPE_NONE, null)
                onDismiss()
            }
            .start()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastY = ev.y
                draggingDown = false
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                val dx = abs(ev.x - downX)
                val dy = ev.y - downY
                if (dy > touchSlop && dy > dx * 1.3f && !scrollView.canScrollVertically(-1)) {
                    draggingDown = true
                    lastY = ev.y
                    setLayerType(LAYER_TYPE_HARDWARE, null)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.recycle()
                velocityTracker = null
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!draggingDown) return super.onTouchEvent(ev)
        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain()
        velocityTracker?.addMovement(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.y - lastY
                lastY = ev.y
                translationY = (translationY + dy).coerceAtLeast(0f)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.computeCurrentVelocity(1000, maxFlingVelocity.toFloat())
                val vy = velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null
                draggingDown = false

                val fraction = translationY / height.coerceAtLeast(1)
                if (vy > minFlingVelocity * 1.2f || fraction > 0.18f) {
                    closeAnimated()
                } else {
                    animate()
                        .translationY(0f)
                        .setDuration(100L)
                        .withEndAction { setLayerType(LAYER_TYPE_NONE, null) }
                        .start()
                }
            }
        }
        return true
    }

    private fun rebuildContent() {
        contentCol.removeAllViews()

        fun sectionHeader(title: String) = TextView(context).apply {
            text = title.uppercase()
            typeface = fonts.bold
            letterSpacing = 0.08f
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(palette.accentColor)
            setPadding(0, context.dp(18), 0, context.dp(6))
        }

        fun divider() = View(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(1))
            setBackgroundColor(palette.hairlineColor)
        }

        fun actionRow(title: String, subtitle: String, closeFirst: Boolean = true, onClick: () -> Unit) =
            LinearLayout(context).apply {
                orientation = VERTICAL
                setPadding(0, context.dp(12), 0, context.dp(12))
                applySelectableRipple()
                setOnClickListener {
                    if (closeFirst) closeAnimated()
                    onClick()
                }
                addView(TextView(context).apply {
                    text = title
                    typeface = fonts.semiBold
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                    setTextColor(palette.onSurfacePrimary)
                })
                addView(TextView(context).apply {
                    text = subtitle
                    typeface = fonts.regular
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTextColor(palette.onSurfaceSecondary)
                    setPadding(0, context.dp(2), 0, 0)
                })
            }

        // Home & Tampilan
        contentCol.addView(sectionHeader("Home & Tampilan"))
        contentCol.addView(MaterialSwitch(context).apply {
            text = "Tampilkan ikon aplikasi di Home"
            typeface = fonts.medium
            setTextColor(palette.onSurfacePrimary)
            isChecked = prefs.showAppIconsOnHome
            setOnCheckedChangeListener { _, checked -> onSetShowIcons(checked) }
        })

        val fontGroup = RadioGroup(context).apply {
            orientation = HORIZONTAL
            setPadding(0, context.dp(6), 0, context.dp(8))
        }
        FontScalePreset.entries.forEach { preset ->
            fontGroup.addView(RadioButton(context).apply {
                text = preset.label
                typeface = fonts.medium
                setTextColor(palette.onSurfacePrimary)
                isChecked = prefs.fontScalePreset == preset
                setPadding(0, 0, context.dp(14), 0)
                setOnClickListener { onSetFontScale(preset) }
            })
        }
        contentCol.addView(fontGroup)
        contentCol.addView(divider())
        contentCol.addView(actionRow("Kelola Aplikasi VIP ($vipCount/8)", "Buka All Apps lalu tekan lama aplikasi") {
            onOpenAllApps()
        })
        contentCol.addView(divider())
        contentCol.addView(actionRow(
            "Aplikasi Tersembunyi (${hiddenApps.size})",
            "Tampilkan kembali aplikasi yang disembunyikan",
            closeFirst = false
        ) {
            showHiddenAppsDialog()
        })

        // Terminal
        contentCol.addView(sectionHeader("Quick Terminal"))
        contentCol.addView(MaterialSwitch(context).apply {
            text = "Auto-fokus keyboard saat geser ke Terminal"
            typeface = fonts.medium
            setTextColor(palette.onSurfacePrimary)
            isChecked = prefs.autoFocusTerminalKeyboard
            setOnCheckedChangeListener { _, checked -> onSetAutoFocusKeyboard(checked) }
        })
        contentCol.addView(divider())
        contentCol.addView(actionRow("Kelola Custom Commands", "Tambah, edit, atau pin prefix pencarian") {
            onOpenCommands()
        })

        // Notifikasi
        contentCol.addView(sectionHeader("Notifikasi"))
        contentCol.addView(actionRow(
            "Akses Notifikasi (${if (isNotifConnected) "Connected" else "Permission Needed"})",
            "Buka pengaturan izin Notification Listener sistem"
        ) {
            onOpenNotificationAccess()
        })
        contentCol.addView(divider())
        contentCol.addView(actionRow("Aturan Filter Notifikasi", "Kelola kata kunci & aplikasi yang masuk Muted") {
            onOpenFilterRules()
        })

        // Backup & Sistem
        contentCol.addView(sectionHeader("Backup & Sistem"))
        contentCol.addView(actionRow("Ekspor Backup JSON", "Simpan VIP, command, aturan filter, & preferensi") {
            onExportBackup()
        })
        contentCol.addView(divider())
        contentCol.addView(actionRow("Impor Backup JSON", "Pulihkan konfigurasi dari file JSON") {
            onImportBackup()
        })
        contentCol.addView(divider())
        contentCol.addView(actionRow("Jadikan Default Home Launcher", "Buka pengaturan aplikasi layar utama Android") {
            onOpenHomeSettings()
        })

        contentCol.addView(TextView(context).apply {
            text = "Tool Launcher v${BuildConfig.VERSION_NAME} · 1:1 Native 120Hz Engine"
            typeface = fonts.regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.onSurfaceSecondary)
            setPadding(0, context.dp(18), 0, 0)
        })
    }

    private fun showHiddenAppsDialog() {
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
            orientation = VERTICAL
            setPadding(context.dp(20), context.dp(12), context.dp(20), context.dp(8))
        }
        val dlg = MaterialAlertDialogBuilder(context)
            .setTitle("Aplikasi Tersembunyi (${hiddenApps.size})")
            .setView(scroll)
            .setNegativeButton("Tutup", null)
            .create()

        hiddenApps.forEach { app ->
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(6), 0, context.dp(6))
            }
            row.addView(TextView(context).apply {
                text = app.label
                typeface = fonts.medium
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(Button(context).apply {
                text = "Tampilkan"
                isAllCaps = false
                setOnClickListener {
                    onUnhideApp(app.packageName)
                    dlg.dismiss()
                    closeAnimated()
                }
            })
            root.addView(row)
        }
        scroll.addView(root)
        dlg.show()
    }
}
