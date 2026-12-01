package com.launcher.app.ui.terminal

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.launcher.app.R
import com.launcher.app.data.prefs.BentoThemeStyle
import com.launcher.app.data.prefs.BentoTileIds
import com.launcher.app.domain.MathResult
import com.launcher.app.domain.TerminalAppItem
import com.launcher.app.domain.TerminalCommand
import com.launcher.app.domain.TerminalParser
import com.launcher.app.domain.TerminalResult
import com.launcher.app.system.AdaptivePalette
import com.launcher.app.system.IconCache
import com.launcher.app.ui.LauncherFonts
import com.launcher.app.ui.applyBorderlessRipple
import com.launcher.app.ui.applySelectableRipple
import com.launcher.app.ui.dp
import com.launcher.app.ui.hideKeyboard
import com.launcher.app.ui.showKeyboard
import com.launcher.app.ui.withAlpha
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

/**
 * Pane 2: Universal Quick Prefix Terminal (100ms debounce, Unit Converter, System Settings Search)
 * + Modular Asymmetric Bento Grid (supports Theme Styles, Bento Editor order/visibility, & Live Android AppWidget).
 */
class TerminalPaneView(
    context: Context,
    private val fonts: LauncherFonts,
    private val iconCache: IconCache,
    private val uiScope: CoroutineScope,
    private val onExecuteResult: (TerminalResult, String) -> Unit,
    private val onEditQuickNoteRequest: () -> Unit,
    private val onCopyCalcText: (String) -> Unit,
    private val onPickAndroidWidget: () -> Unit,
    private val onOpenCommandManager: () -> Unit,
    private val onOpenSettings: () -> Unit
) : LinearLayout(context) {

    private var palette: AdaptivePalette = AdaptivePalette.DefaultDark
    private var bentoThemeStyle: BentoThemeStyle = BentoThemeStyle.SOLID_PASTEL
    private var fontScale: Float = 1.0f
    private var apps: List<TerminalAppItem> = emptyList()
    private var commands: List<TerminalCommand> = emptyList()
    private var currentResults: List<TerminalResult> = emptyList()
    private var quickNoteText: String = ""
    private var lastCalcResultText: String = ""
    private var bentoOrder: List<String> = BentoTileIds.DEFAULT_ORDER
    private var disabledBentoTiles: Set<String> = emptySet()
    private var isPaneActive: Boolean = false
    private var parseJob: Job? = null
    private var navBarBottomPx = 0
    private var hostedWidgetView: View? = null

    private val promptSign: TextView
    private val inputField: EditText
    private val clearBtn: ImageButton
    private val cmdBtn: ImageButton
    private val settingsBtn: ImageButton
    private val promptUnderline: View
    private val resultsRecycler: RecyclerView
    private val resultsAdapter: ResultsAdapter
    private val bentoScroll: ScrollView
    private val bentoRoot: LinearLayout
    private val chipsRecycler: RecyclerView
    private val chipsAdapter: ChipsAdapter

    // Live cached stats updated off-thread
    private var cachedBatteryPct = -1
    private var cachedCharging = false
    private var cachedTempC = 0
    private var cachedAvailGb = 0.0
    private var cachedTotalGb = 4.0
    private var cachedFreeGb = 0.0
    private var cachedDayFrac = 0.5f

    private var batteryPctTv: TextView? = null
    private var batterySubTv: TextView? = null
    private var ramValTv: TextView? = null
    private var ramTotalTv: TextView? = null
    private var storageTv: TextView? = null
    private var noteBodyTv: TextView? = null
    private var dayProgressTv: TextView? = null
    private var dayBarFill: View? = null
    private var dayBarTrack: View? = null
    private var lastCalcTv: TextView? = null
    private var lastCalcIcon: ImageView? = null
    private val topAppIcons = mutableListOf<ImageView>()

    init {
        orientation = VERTICAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        setPadding(context.dp(24), context.dp(18), context.dp(24), context.dp(34))

        val promptRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(18)
            }
            setPadding(0, context.dp(4), 0, context.dp(6))
        }

        promptSign = TextView(context).apply {
            text = ">"
            typeface = fonts.monoBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setPadding(0, 0, context.dp(10), 0)
        }

        inputField = EditText(context).apply {
            background = null
            typeface = fonts.monoBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            hint = "app, g kueri, wifi, = 10 km to mi"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }

        clearBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            applyBorderlessRipple()
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            isVisible = false
            layoutParams = LayoutParams(context.dp(34), context.dp(34))
            setOnClickListener { inputField.setText("") }
        }

        cmdBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_terminal)
            applyBorderlessRipple()
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LayoutParams(context.dp(34), context.dp(34))
            setOnClickListener { onOpenCommandManager() }
        }

        settingsBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_settings)
            applyBorderlessRipple()
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LayoutParams(context.dp(34), context.dp(34))
            setOnClickListener { onOpenSettings() }
        }

        promptRow.addView(promptSign)
        promptRow.addView(inputField)
        promptRow.addView(clearBtn)
        promptRow.addView(cmdBtn)
        promptRow.addView(settingsBtn)
        addView(promptRow)

        promptUnderline = View(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(1)).apply {
                bottomMargin = context.dp(12)
            }
        }
        addView(promptUnderline)

        bentoRoot = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            setPadding(0, context.dp(2), 0, context.dp(14))
        }
        bentoScroll = ScrollView(context).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            addView(bentoRoot)
        }
        addView(bentoScroll)

        resultsAdapter = ResultsAdapter()
        resultsRecycler = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = resultsAdapter
            itemAnimator = null
            setItemViewCacheSize(16)
            overScrollMode = View.OVER_SCROLL_NEVER
            isVisible = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        addView(resultsRecycler)

        chipsAdapter = ChipsAdapter()
        chipsRecycler = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
            adapter = chipsAdapter
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(6)
            }
        }
        addView(chipsRecycler)

        inputField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val hasText = !s.isNullOrEmpty()
                clearBtn.isVisible = hasText
                cmdBtn.isVisible = !hasText
                settingsBtn.isVisible = !hasText
                bentoScroll.isVisible = !hasText
                resultsRecycler.isVisible = hasText
                if (hasText && isPaneActive) {
                    reparseAsync(100L)
                } else if (!hasText) {
                    parseJob?.cancel()
                    currentResults = emptyList()
                    resultsAdapter.submitList(emptyList())
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        inputField.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                currentResults.firstOrNull()?.let { executeAndMaybeClear(it) }
                true
            } else false
        }

        applyTheme(palette, fontScale, bentoThemeStyle)
        rebuildBentoGrid()
        refreshBentoStats()
    }

    fun setHostedAndroidWidget(widgetView: View?) {
        (hostedWidgetView?.parent as? ViewGroup)?.removeView(hostedWidgetView)
        hostedWidgetView = widgetView
        rebuildBentoGrid()
    }

    fun updateBentoLayoutConfig(order: List<String>, disabled: Set<String>) {
        if (bentoOrder == order && disabledBentoTiles == disabled) return
        bentoOrder = order
        disabledBentoTiles = disabled
        rebuildBentoGrid()
    }

    private fun styledTileDrawable(pastelHex: String): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = context.dp(18).toFloat()
        when (bentoThemeStyle) {
            BentoThemeStyle.SOLID_PASTEL -> setColor(Color.parseColor(pastelHex))
            BentoThemeStyle.MONOCHROME -> {
                val base = if (palette.isDarkWallpaper) Color.parseColor("#1E2430") else Color.parseColor("#E2E8F0")
                setColor(base)
            }
            BentoThemeStyle.TRANSLUCENT -> {
                val c = Color.parseColor(pastelHex)
                setColor(c.withAlpha(0.16f))
                setStroke(context.dp(1), c.withAlpha(0.32f))
            }
        }
    }

    private fun inkPrimary(): Int = when (bentoThemeStyle) {
        BentoThemeStyle.SOLID_PASTEL -> Color.parseColor("#0F172A")
        BentoThemeStyle.MONOCHROME -> palette.onSurfacePrimary
        BentoThemeStyle.TRANSLUCENT -> palette.onSurfacePrimary
    }

    private fun inkSecondary(): Int = when (bentoThemeStyle) {
        BentoThemeStyle.SOLID_PASTEL -> Color.parseColor("#1E293B")
        BentoThemeStyle.MONOCHROME -> palette.onSurfaceSecondary
        BentoThemeStyle.TRANSLUCENT -> palette.onSurfaceSecondary
    }

    private fun rebuildBentoGrid() {
        (hostedWidgetView?.parent as? ViewGroup)?.removeView(hostedWidgetView)
        bentoRoot.removeAllViews()
        topAppIcons.clear()
        batteryPctTv = null; batterySubTv = null
        ramValTv = null; ramTotalTv = null; storageTv = null
        noteBodyTv = null; dayProgressTv = null; dayBarFill = null; dayBarTrack = null
        lastCalcTv = null; lastCalcIcon = null

        val gap = context.dp(10)
        val activeIds = bentoOrder.filter { !disabledBentoTiles.contains(it) }

        // Pair tiles into super-asymmetric rows; ANDROID_WIDGET always gets a full-width slot when enabled
        val pairedPool = activeIds.filter { it != BentoTileIds.ANDROID_WIDGET }
        val rowSpecs = listOf(
            Triple(154, 1.55f, 1.0f),
            Triple(138, 1.0f, 1.32f),
            Triple(80, 1.75f, 1.0f)
        )

        var idx = 0
        var rowIndex = 0
        while (idx < pairedPool.size) {
            val leftId = pairedPool[idx]
            val rightId = pairedPool.getOrNull(idx + 1)
            val (heightDp, w1, w2) = rowSpecs[rowIndex % rowSpecs.size]

            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(heightDp)).apply {
                    bottomMargin = gap
                }
            }
            val leftView = buildTileView(leftId)
            leftView.layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, if (rightId != null) w1 else 1f).apply {
                if (rightId != null) marginEnd = gap
            }
            row.addView(leftView)

            if (rightId != null) {
                val rightView = buildTileView(rightId)
                rightView.layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, w2)
                row.addView(rightView)
            }
            bentoRoot.addView(row)
            idx += 2
            rowIndex++
        }

        // Full-width Android Native AppWidget Slot (if enabled)
        if (BentoTileIds.ANDROID_WIDGET in activeIds) {
            val widgetSlot = FrameLayout(context).apply {
                background = styledTileDrawable("#9FC3E8")
                setPadding(context.dp(10), context.dp(10), context.dp(10), context.dp(10))
                layoutParams = LayoutParams(
                    LayoutParams.MATCH_PARENT,
                    if (hostedWidgetView != null) context.dp(150) else context.dp(68)
                )
            }
            val hw = hostedWidgetView
            if (hw != null) {
                hw.layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                widgetSlot.addView(hw)
            } else {
                val addTv = TextView(context).apply {
                    text = "+ Pasang Widget Android Asli"
                    typeface = fonts.semiBold
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(inkPrimary())
                    gravity = Gravity.CENTER
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                    setOnClickListener { onPickAndroidWidget() }
                }
                widgetSlot.addView(addTv)
            }
            bentoRoot.addView(widgetSlot)
        }

        bindCachedStatsToViews()
        refreshTopAppsTile()
    }

    private fun buildTileView(tileId: String): View = when (tileId) {
        BentoTileIds.BATTERY -> LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            background = styledTileDrawable("#7CD4A6")
            setPadding(context.dp(14), context.dp(14), context.dp(14), context.dp(14))
            setOnClickListener {
                try {
                    context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                    try {
                        context.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {}
                }
            }
            batteryPctTv = TextView(context).apply {
                typeface = fonts.bold
                fontFeatureSettings = "tnum"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f * fontScale)
                setTextColor(inkPrimary())
            }.also { addView(it) }
            batterySubTv = TextView(context).apply {
                typeface = fonts.medium
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * fontScale)
                setTextColor(inkSecondary())
                setPadding(0, context.dp(4), 0, 0)
            }.also { addView(it) }
        }

        BentoTileIds.MEMORY -> LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            background = styledTileDrawable("#9FC3E8")
            setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
            addView(TextView(context).apply {
                text = "RAM BEBAS"
                typeface = fonts.semiBold
                letterSpacing = 0.06f
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(inkSecondary())
            })
            ramValTv = TextView(context).apply {
                typeface = fonts.bold
                fontFeatureSettings = "tnum"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19.5f * fontScale)
                setTextColor(inkPrimary())
                setPadding(0, context.dp(4), 0, 0)
            }.also { addView(it) }
            ramTotalTv = TextView(context).apply {
                typeface = fonts.regular
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(inkSecondary())
            }.also { addView(it) }
            storageTv = TextView(context).apply {
                typeface = fonts.medium
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(inkSecondary())
                setPadding(0, context.dp(10), 0, 0)
            }.also { addView(it) }
        }

        BentoTileIds.TOP_APPS -> LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            background = styledTileDrawable("#C3A3EA")
            setPadding(context.dp(10), context.dp(10), context.dp(10), context.dp(10))
            for (r in 0..1) {
                val iconRow = LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER
                    layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
                }
                for (c in 0..1) {
                    val iv = ImageView(context).apply {
                        layoutParams = LayoutParams(context.dp(36), context.dp(36)).apply {
                            marginStart = context.dp(7)
                            marginEnd = context.dp(7)
                        }
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        applyBorderlessRipple()
                    }
                    topAppIcons.add(iv)
                    iconRow.addView(iv)
                }
                addView(iconRow)
            }
        }

        BentoTileIds.NOTE -> LinearLayout(context).apply {
            orientation = VERTICAL
            background = styledTileDrawable("#E7BE73")
            setPadding(context.dp(15), context.dp(13), context.dp(15), context.dp(13))
            setOnClickListener { onEditQuickNoteRequest() }
            addView(TextView(context).apply {
                text = "Catatan"
                typeface = fonts.bold
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f * fontScale)
                setTextColor(inkPrimary())
            })
            noteBodyTv = TextView(context).apply {
                text = quickNoteText.ifBlank { "Ketuk untuk catat cepat..." }
                typeface = fonts.regular
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * fontScale)
                setTextColor(inkSecondary())
                maxLines = 4
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, context.dp(5), 0, 0)
            }.also { addView(it) }
        }

        BentoTileIds.DAY_PROGRESS -> LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = styledTileDrawable("#E08986")
            setPadding(context.dp(15), context.dp(12), context.dp(15), context.dp(12))
            dayProgressTv = TextView(context).apply {
                typeface = fonts.semiBold
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * fontScale)
                setTextColor(inkPrimary())
                setPadding(0, 0, 0, context.dp(8))
            }.also { addView(it) }
            val bar = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(5))
            }
            dayBarFill = View(context).apply {
                setBackgroundColor(inkPrimary())
                layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, cachedDayFrac)
            }.also { bar.addView(it) }
            dayBarTrack = View(context).apply {
                setBackgroundColor(inkPrimary().withAlpha(0.22f))
                layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f - cachedDayFrac)
            }.also { bar.addView(it) }
            addView(bar)
        }

        else -> LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            background = styledTileDrawable("#85D4D0")
            setPadding(context.dp(10), context.dp(10), context.dp(10), context.dp(10))
            setOnClickListener {
                if (lastCalcResultText.isNotBlank()) {
                    onCopyCalcText(lastCalcResultText)
                } else {
                    inputField.setText("= ")
                    inputField.setSelection(2)
                    inputField.showKeyboard()
                }
            }
            lastCalcTv = TextView(context).apply {
                text = if (lastCalcResultText.isNotBlank()) "= $lastCalcResultText" else "= hitung"
                typeface = fonts.monoBold
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(inkPrimary())
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }.also { addView(it) }
            lastCalcIcon = ImageView(context).apply {
                setImageResource(R.drawable.ic_copy)
                setColorFilter(inkPrimary())
                isVisible = lastCalcResultText.isNotBlank()
                layoutParams = LayoutParams(context.dp(15), context.dp(15)).apply {
                    marginStart = context.dp(6)
                }
            }.also { addView(it) }
        }
    }

    private fun bindCachedStatsToViews() {
        batteryPctTv?.text = if (cachedBatteryPct >= 0) "$cachedBatteryPct%" else "--%"
        batterySubTv?.text = buildString {
            append(if (cachedCharging) "Mengisi" else "Baterai")
            if (cachedTempC > 0) append(" · ${cachedTempC}°C")
        }
        ramValTv?.text = String.format(Locale.US, "%.1f GB", cachedAvailGb)
        ramTotalTv?.text = String.format(Locale.US, "/ %.0f GB", cachedTotalGb)
        storageTv?.text = String.format(Locale.US, "%.0f GB bebas", cachedFreeGb)
        val dayPct = (cachedDayFrac * 100).toInt()
        dayProgressTv?.text = "Hari ini · $dayPct%"
        (dayBarFill?.layoutParams as? LayoutParams)?.weight = cachedDayFrac
        (dayBarTrack?.layoutParams as? LayoutParams)?.weight = 1f - cachedDayFrac
        dayBarFill?.requestLayout()
    }

    fun applySystemInsets(top: Int, navBottom: Int) {
        navBarBottomPx = navBottom
        setPadding(context.dp(24), top + context.dp(14), context.dp(24), navBottom + context.dp(34))
    }

    /** Pure GPU translationY shift above keyboard — ZERO requestLayout() on 3-pane root! */
    fun applyImeTranslation(imeBottomPx: Int) {
        val shift = (imeBottomPx - navBarBottomPx - context.dp(26)).coerceAtLeast(0).toFloat()
        chipsRecycler.translationY = -shift
    }

    private var hasAppliedTheme = false

    fun applyTheme(newPalette: AdaptivePalette, newFontScale: Float, newBentoStyle: BentoThemeStyle) {
        if (hasAppliedTheme && palette == newPalette && fontScale == newFontScale && bentoThemeStyle == newBentoStyle) return
        hasAppliedTheme = true
        palette = newPalette
        fontScale = newFontScale
        bentoThemeStyle = newBentoStyle

        promptSign.setTextColor(palette.onSurfacePrimary)
        inputField.setTextColor(palette.onSurfacePrimary)
        inputField.setHintTextColor(palette.onSurfaceSecondary.withAlpha(0.60f))
        clearBtn.setColorFilter(palette.onSurfaceSecondary)
        cmdBtn.setColorFilter(palette.onSurfaceSecondary)
        settingsBtn.setColorFilter(palette.onSurfaceSecondary)
        promptUnderline.setBackgroundColor(palette.hairlineColor)

        rebuildBentoGrid()
        if (isPaneActive) {
            if (resultsAdapter.itemCount > 0) resultsAdapter.notifyItemRangeChanged(0, resultsAdapter.itemCount, "theme")
            if (chipsAdapter.itemCount > 0) chipsAdapter.notifyItemRangeChanged(0, chipsAdapter.itemCount, "theme")
        }
    }

    fun updateBentoUserContent(note: String, lastCalc: String) {
        quickNoteText = note
        lastCalcResultText = lastCalc
        noteBodyTv?.text = note.ifBlank { "Ketuk untuk catat cepat..." }
        lastCalcTv?.text = if (lastCalc.isNotBlank()) "= $lastCalc" else "= hitung"
        lastCalcIcon?.isVisible = lastCalc.isNotBlank()
    }

    fun updateData(newApps: List<TerminalAppItem>, newCommands: List<TerminalCommand>) {
        apps = newApps
        commands = newCommands
        val chips = buildList {
            commands.filter { it.isPinnedChip }.forEach { add(it.prefix) }
            add("=")
            add("!")
        }.distinct()
        chipsAdapter.submit(chips)
        refreshTopAppsTile()
        if (isPaneActive && inputField.text.isNotEmpty()) {
            reparseAsync(100L)
        }
    }

    private fun refreshTopAppsTile() {
        if (topAppIcons.isEmpty()) return
        val top4 = apps
            .sortedWith(compareByDescending<TerminalAppItem> { it.launchCount }.thenBy { it.label.lowercase() })
            .take(4)

        topAppIcons.forEachIndexed { idx, iv ->
            val app = top4.getOrNull(idx)
            if (app == null) {
                iv.setImageDrawable(null)
                iv.setOnClickListener(null)
            } else {
                val cached = iconCache.getCached(app.packageName, app.activityName)
                if (cached != null) {
                    iv.setImageBitmap(cached)
                } else {
                    uiScope.launch {
                        val bmp = iconCache.loadIcon(app.packageName, app.activityName)
                        if (bmp != null) iv.setImageBitmap(bmp)
                    }
                }
                iv.setOnClickListener {
                    onExecuteResult(TerminalResult.AppLaunchAction(app, app.launchCount), app.label)
                }
            }
        }
    }

    fun refreshBentoStats() {
        uiScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                    cachedBatteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
                    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                    cachedCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                    cachedTempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10
                } catch (_: Exception) {}

                try {
                    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                    val memInfo = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(memInfo)
                    cachedAvailGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
                    cachedTotalGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
                    val stat = StatFs(Environment.getDataDirectory().path)
                    cachedFreeGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
                } catch (_: Exception) {}

                val cal = Calendar.getInstance()
                val minsPassed = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                cachedDayFrac = (minsPassed / 1440f).coerceIn(0.01f, 0.99f)
            }
            bindCachedStatsToViews()
        }
    }

    fun onPaneBecameActive(autoFocus: Boolean) {
        isPaneActive = true
        refreshBentoStats()
        refreshTopAppsTile()
        if (inputField.text.isNotEmpty()) {
            reparseAsync(0L)
        }
        if (autoFocus) {
            inputField.showKeyboard()
        }
    }

    fun onPaneBecameInactive() {
        isPaneActive = false
        parseJob?.cancel()
        inputField.hideKeyboard()
    }

    private fun reparseAsync(debounceMs: Long = 100L) {
        val raw = inputField.text.toString()
        val appsSnap = apps
        val cmdsSnap = commands
        parseJob?.cancel()
        parseJob = uiScope.launch {
            if (debounceMs > 0L && raw.isNotEmpty()) {
                delay(debounceMs)
            }
            val parsed = withContext(Dispatchers.Default) {
                TerminalParser.parse(raw, appsSnap, cmdsSnap)
            }
            currentResults = parsed
            resultsAdapter.submitList(parsed)
        }
    }

    private fun executeAndMaybeClear(result: TerminalResult) {
        val rawQuery = inputField.text.toString().trim()
        onExecuteResult(result, rawQuery)
        if (result !is TerminalResult.CalculatorResult && result !is TerminalResult.UnitConversionResult) {
            inputField.setText("")
            inputField.hideKeyboard()
        }
    }

    private inner class ResultsAdapter :
        ListAdapter<TerminalResult, ResultsAdapter.ResultVH>(ResultDiff) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ResultVH {
            val row = LinearLayout(parent.context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = parent.context.dp(46)
                setPadding(0, parent.context.dp(7), 0, parent.context.dp(7))
                applySelectableRipple()
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                )
            }
            return ResultVH(row)
        }

        override fun onBindViewHolder(holder: ResultVH, position: Int) {
            holder.bind(getItem(position), position == 0)
        }

        inner class ResultVH(private val row: LinearLayout) : RecyclerView.ViewHolder(row) {
            private val iconView = ImageView(row.context).apply {
                layoutParams = LayoutParams(row.context.dp(32), row.context.dp(32)).apply {
                    marginEnd = row.context.dp(14)
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            private val textCol = LinearLayout(row.context).apply {
                orientation = VERTICAL
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            }
            private val primaryTv = TextView(row.context).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            private val secondaryTv = TextView(row.context).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                isVisible = false
            }
            private val trailingTv = TextView(row.context).apply {
                typeface = fonts.monoBold
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                isVisible = false
            }
            private val trailingIcon = ImageView(row.context).apply {
                layoutParams = LayoutParams(row.context.dp(18), row.context.dp(18))
                isVisible = false
            }
            private var boundAppKey = ""

            init {
                textCol.addView(primaryTv)
                textCol.addView(secondaryTv)
                row.addView(iconView)
                row.addView(textCol)
                row.addView(trailingTv)
                row.addView(trailingIcon)
            }

            fun bind(result: TerminalResult, isPrimary: Boolean) {
                row.setOnClickListener { executeAndMaybeClear(result) }
                iconView.isVisible = false
                secondaryTv.isVisible = false
                trailingTv.isVisible = false
                trailingIcon.isVisible = false
                boundAppKey = ""

                when (result) {
                    is TerminalResult.UnitConversionResult -> {
                        primaryTv.typeface = fonts.bold
                        primaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f * fontScale)
                        primaryTv.text = "= ${result.formattedResult}"
                        primaryTv.setTextColor(palette.accentColor)
                        secondaryTv.isVisible = true
                        secondaryTv.text = "Konversi satuan · ketuk untuk salin"
                        secondaryTv.typeface = fonts.regular
                        secondaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * fontScale)
                        secondaryTv.setTextColor(palette.onSurfaceSecondary)
                        trailingIcon.isVisible = true
                        trailingIcon.setImageResource(R.drawable.ic_copy)
                        trailingIcon.setColorFilter(palette.accentColor)
                    }

                    is TerminalResult.CalculatorResult -> {
                        primaryTv.typeface = fonts.bold
                        primaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f * fontScale)
                        when (val math = result.mathResult) {
                            is MathResult.Success -> {
                                primaryTv.text = "= ${math.formatted}"
                                primaryTv.setTextColor(palette.accentColor)
                                secondaryTv.isVisible = true
                                secondaryTv.text = "Ketuk atau tekan Enter untuk salin"
                                secondaryTv.typeface = fonts.regular
                                secondaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * fontScale)
                                secondaryTv.setTextColor(palette.onSurfaceSecondary)
                                trailingIcon.isVisible = true
                                trailingIcon.setImageResource(R.drawable.ic_copy)
                                trailingIcon.setColorFilter(palette.accentColor)
                            }
                            is MathResult.Incomplete -> {
                                primaryTv.text = "Ketik angka atau konversi satuan..."
                                primaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f * fontScale)
                                primaryTv.setTextColor(palette.onSurfaceSecondary)
                                secondaryTv.isVisible = true
                                secondaryTv.text = "Contoh: = 150000 * 12% atau = 10 km to mi"
                                secondaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * fontScale)
                                secondaryTv.setTextColor(palette.onSurfaceSecondary.withAlpha(0.75f))
                            }
                            is MathResult.Error -> {
                                primaryTv.text = math.message
                                primaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f * fontScale)
                                primaryTv.setTextColor(palette.onSurfacePrimary)
                            }
                        }
                    }

                    is TerminalResult.WebCommandAction -> {
                        primaryTv.typeface = fonts.monoBold
                        primaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * fontScale)
                        primaryTv.text = "Cari ${result.command.label}: ${result.rawQuery} ↵"
                        primaryTv.setTextColor(palette.accentColor)
                    }

                    is TerminalResult.SystemSettingAction -> {
                        iconView.isVisible = true
                        iconView.setImageResource(R.drawable.ic_settings)
                        iconView.setColorFilter(palette.accentColor)
                        primaryTv.typeface = fonts.semiBold
                        primaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * fontScale)
                        primaryTv.text = result.setting.title
                        primaryTv.setTextColor(palette.onSurfacePrimary)
                        secondaryTv.isVisible = true
                        secondaryTv.text = "Pengaturan · ${result.setting.subtitle}"
                        secondaryTv.typeface = fonts.regular
                        secondaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * fontScale)
                        secondaryTv.setTextColor(palette.onSurfaceSecondary)
                    }

                    is TerminalResult.AppLaunchAction -> bindAppRow(result.app, isPrimary, isInfoMode = false)
                    is TerminalResult.AppInfoAction -> bindAppRow(result.app, isPrimary, isInfoMode = true)
                }
            }

            private fun bindAppRow(app: TerminalAppItem, isPrimary: Boolean, isInfoMode: Boolean) {
                val key = "${app.packageName}/${app.activityName}"
                boundAppKey = key
                iconView.isVisible = true
                iconView.clearColorFilter()
                val cached = iconCache.getCached(app.packageName, app.activityName)
                if (cached != null) {
                    iconView.setImageBitmap(cached)
                } else {
                    iconView.setImageDrawable(null)
                    uiScope.launch {
                        val bmp = iconCache.loadIcon(app.packageName, app.activityName)
                        if (bmp != null && boundAppKey == key) iconView.setImageBitmap(bmp)
                    }
                }
                primaryTv.typeface = fonts.semiBold
                primaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f * fontScale)
                primaryTv.text = app.label
                primaryTv.setTextColor(palette.onSurfacePrimary)

                if (isInfoMode) {
                    trailingIcon.isVisible = true
                    trailingIcon.setImageResource(R.drawable.ic_info)
                    trailingIcon.setColorFilter(palette.accentColor)
                } else if (isPrimary) {
                    trailingTv.isVisible = true
                    trailingTv.text = "↵"
                    trailingTv.setTextColor(palette.accentColor)
                }
            }
        }
    }

    private object ResultDiff : DiffUtil.ItemCallback<TerminalResult>() {
        override fun areItemsTheSame(a: TerminalResult, b: TerminalResult): Boolean = when {
            a is TerminalResult.AppLaunchAction && b is TerminalResult.AppLaunchAction ->
                a.app.packageName == b.app.packageName && a.app.activityName == b.app.activityName
            a is TerminalResult.AppInfoAction && b is TerminalResult.AppInfoAction ->
                a.app.packageName == b.app.packageName && a.app.activityName == b.app.activityName
            a is TerminalResult.WebCommandAction && b is TerminalResult.WebCommandAction ->
                a.command.prefix == b.command.prefix && a.rawQuery == b.rawQuery
            a is TerminalResult.SystemSettingAction && b is TerminalResult.SystemSettingAction ->
                a.setting.id == b.setting.id
            a is TerminalResult.UnitConversionResult && b is TerminalResult.UnitConversionResult ->
                a.expression == b.expression
            a is TerminalResult.CalculatorResult && b is TerminalResult.CalculatorResult -> true
            else -> false
        }
        override fun areContentsTheSame(a: TerminalResult, b: TerminalResult) = a == b
    }

    private inner class ChipsAdapter : RecyclerView.Adapter<ChipsAdapter.ChipVH>() {
        private var chips: List<String> = emptyList()

        fun submit(newChips: List<String>) {
            if (chips == newChips) return
            chips = newChips
            notifyDataSetChanged()
        }

        override fun getItemCount() = chips.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChipVH {
            val tv = TextView(parent.context).apply {
                typeface = fonts.monoBold
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setPadding(parent.context.dp(10), parent.context.dp(8), parent.context.dp(14), parent.context.dp(8))
                applyBorderlessRipple()
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.WRAP_CONTENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                )
            }
            return ChipVH(tv)
        }

        override fun onBindViewHolder(holder: ChipVH, position: Int) {
            val prefix = chips[position]
            holder.tv.text = prefix
            holder.tv.setTextColor(palette.onSurfacePrimary)
            holder.tv.setOnClickListener {
                val text = "$prefix "
                inputField.setText(text)
                inputField.setSelection(text.length)
                inputField.showKeyboard()
            }
        }

        inner class ChipVH(val tv: TextView) : RecyclerView.ViewHolder(tv)
    }
}
