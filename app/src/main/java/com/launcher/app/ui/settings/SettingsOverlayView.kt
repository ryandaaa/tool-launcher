package com.launcher.app.ui.settings

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.launcher.app.BuildConfig
import com.launcher.app.R
import com.launcher.app.data.prefs.BentoThemeStyle
import com.launcher.app.data.prefs.FontScalePreset
import com.launcher.app.data.prefs.HomeClockAlignment
import com.launcher.app.data.prefs.LauncherUserPreferences
import com.launcher.app.system.AdaptivePalette
import com.launcher.app.system.InstalledApp
import com.launcher.app.ui.CustomSheetHost
import com.launcher.app.ui.LauncherFonts
import com.launcher.app.ui.applyBorderlessRipple
import com.launcher.app.ui.applySelectableRipple
import com.launcher.app.ui.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 120Hz In-Window Solid Settings Overlay using 100% custom flat selectors & toggles
 * (zero stock Switch/RadioButton/AlertDialog, zero dots, zero side borders).
 */
class SettingsOverlayView(
    context: Context,
    private val fonts: LauncherFonts,
    private val sheetHost: CustomSheetHost,
    private val onSetShowIcons: (Boolean) -> Unit,
    private val onSetFontScale: (FontScalePreset) -> Unit,
    private val onSetBentoTheme: (BentoThemeStyle) -> Unit,
    private val onSetClockAlignment: (HomeClockAlignment) -> Unit,
    private val onSetAutoFocusKeyboard: (Boolean) -> Unit,
    private val onOpenAllApps: () -> Unit,
    private val onOpenBentoEditor: () -> Unit,
    private val onPickAndroidWidget: () -> Unit,
    private val onRemoveAndroidWidget: () -> Unit,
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

        fun fieldLabel(title: String) = TextView(context).apply {
            text = title
            typeface = fonts.medium
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(palette.onSurfaceSecondary)
            setPadding(0, context.dp(8), 0, context.dp(2))
        }

        fun divider() = sheetHost.makeHairline()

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

        // 1. Home & Tema
        contentCol.addView(sectionHeader("Home & Tema"))
        contentCol.addView(sheetHost.makeToggleRow(
            label = "Tampilkan ikon aplikasi di Home",
            subtitle = "Matikan untuk gaya teks minimalis penuh",
            initialValue = prefs.showAppIconsOnHome,
            onChanged = onSetShowIcons
        ))
        contentCol.addView(divider())

        contentCol.addView(fieldLabel("Gaya Tema Bento & Action Center"))
        contentCol.addView(sheetHost.makeSegmentSelector(
            options = BentoThemeStyle.entries.map { it.label },
            selectedIndex = BentoThemeStyle.entries.indexOf(prefs.bentoThemeStyle).coerceAtLeast(0),
            onSelected = { idx -> onSetBentoTheme(BentoThemeStyle.entries[idx]) }
        ))

        contentCol.addView(fieldLabel("Posisi Jam Home"))
        contentCol.addView(sheetHost.makeSegmentSelector(
            options = HomeClockAlignment.entries.map { it.label },
            selectedIndex = HomeClockAlignment.entries.indexOf(prefs.homeClockAlignment).coerceAtLeast(0),
            onSelected = { idx -> onSetClockAlignment(HomeClockAlignment.entries[idx]) }
        ))

        contentCol.addView(fieldLabel("Skala Ukuran Teks"))
        contentCol.addView(sheetHost.makeSegmentSelector(
            options = FontScalePreset.entries.map { it.label },
            selectedIndex = FontScalePreset.entries.indexOf(prefs.fontScalePreset).coerceAtLeast(0),
            onSelected = { idx -> onSetFontScale(FontScalePreset.entries[idx]) }
        ))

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
            showHiddenAppsSheet()
        })

        // 2. Bento Grid & Widget Android
        contentCol.addView(sectionHeader("Bento Grid & Widget"))
        contentCol.addView(actionRow("Atur Isi & Urutan Bento Grid", "Aktifkan/nonaktifkan dan pindah posisi tile") {
            onOpenBentoEditor()
        })
        contentCol.addView(divider())
        contentCol.addView(actionRow(
            title = if (prefs.appWidgetId != -1) "Ganti Widget Android Asli" else "Pasang Widget Android Asli",
            subtitle = "Tampilkan widget dari aplikasi lain di Pane 2"
        ) {
            onPickAndroidWidget()
        })
        if (prefs.appWidgetId != -1) {
            contentCol.addView(divider())
            contentCol.addView(actionRow("Hapus Widget Android Terpasang", "Kosongkan slot widget pihak ketiga") {
                onRemoveAndroidWidget()
            })
        }

        // 3. Quick Terminal
        contentCol.addView(sectionHeader("Quick Terminal"))
        contentCol.addView(sheetHost.makeToggleRow(
            label = "Auto-fokus keyboard di Pane 2",
            subtitle = "Buka keyboard otomatis saat geser ke Terminal",
            initialValue = prefs.autoFocusTerminalKeyboard,
            onChanged = onSetAutoFocusKeyboard
        ))
        contentCol.addView(divider())
        contentCol.addView(actionRow("Kelola Custom Commands", "Tambah, edit, atau pin prefix pencarian") {
            onOpenCommands()
        })

        // 4. Notifikasi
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

        // 5. Backup & Sistem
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

    private fun showHiddenAppsSheet() {
        sheetHost.showCustomSheet(
            title = "Aplikasi Tersembunyi (${hiddenApps.size})",
            subtitle = if (hiddenApps.isEmpty()) "Tekan lama aplikasi di All Apps untuk menyembunyikan" else null
        ) { container ->
            if (hiddenApps.isEmpty()) {
                container.addView(TextView(context).apply {
                    text = "Belum ada aplikasi yang disembunyikan."
                    typeface = fonts.regular
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(palette.onSurfaceSecondary)
                    setPadding(0, context.dp(12), 0, context.dp(12))
                })
                return@showCustomSheet
            }
            hiddenApps.forEachIndexed { idx, app ->
                val row = LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, context.dp(10), 0, context.dp(10))
                }
                row.addView(TextView(context).apply {
                    text = app.label
                    typeface = fonts.semiBold
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setTextColor(palette.onSurfacePrimary)
                    layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(sheetHost.makeFlatButton("Tampilkan", isPrimary = false) {
                    onUnhideApp(app.packageName)
                    sheetHost.dismiss()
                    closeAnimated()
                })
                container.addView(row)
                if (idx < hiddenApps.lastIndex) container.addView(sheetHost.makeHairline())
            }
        }
    }
}
