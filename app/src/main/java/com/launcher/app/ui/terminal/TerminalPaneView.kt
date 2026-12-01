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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.launcher.app.R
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
 * Pane 2: Quick Prefix Terminal (100ms debounce) + Super-Asymmetric 6-Tile 15%-Tint Bento Grid when idle.
 */
class TerminalPaneView(
    context: Context,
    private val fonts: LauncherFonts,
    private val iconCache: IconCache,
    private val uiScope: CoroutineScope,
    private val onExecuteResult: (TerminalResult) -> Unit,
    private val onSaveQuickNote: (String) -> Unit,
    private val onCopyCalcText: (String) -> Unit,
    private val onOpenCommandManager: () -> Unit,
    private val onOpenSettings: () -> Unit
) : LinearLayout(context) {

    private var palette: AdaptivePalette = AdaptivePalette.DefaultDark
    private var fontScale: Float = 1.0f
    private var apps: List<TerminalAppItem> = emptyList()
    private var commands: List<TerminalCommand> = emptyList()
    private var currentResults: List<TerminalResult> = emptyList()
    private var quickNoteText: String = ""
    private var lastCalcResultText: String = ""
    private var isPaneActive: Boolean = false
    private var parseJob: Job? = null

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

    // Bento Tile references
    private lateinit var tileBattery: LinearLayout
    private lateinit var batteryPctTv: TextView
    private lateinit var batterySubTv: TextView

    private lateinit var tileMemory: LinearLayout
    private lateinit var ramLabelTv: TextView
    private lateinit var ramValTv: TextView
    private lateinit var ramTotalTv: TextView
    private lateinit var storageTv: TextView

    private lateinit var tileTopApps: LinearLayout
    private val topAppIcons = mutableListOf<ImageView>()

    private lateinit var tileNote: LinearLayout
    private lateinit var noteHeaderTv: TextView
    private lateinit var noteBodyTv: TextView

    private lateinit var tileDayProgress: LinearLayout
    private lateinit var dayProgressTv: TextView
    private lateinit var dayBarTrack: View
    private lateinit var dayBarFill: View

    private lateinit var tileLastCalc: LinearLayout
    private lateinit var lastCalcTv: TextView
    private lateinit var lastCalcIcon: ImageView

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
            hint = "cari app, g kueri, = hitung"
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

        // Super-Asymmetric 6-Tile 15%-Tint Bento Grid (shown when prompt is empty)
        bentoRoot = buildAsymmetricBentoGrid()
        bentoScroll = ScrollView(context).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            addView(bentoRoot)
        }
        addView(bentoScroll)

        // Results RecyclerView (shown only when user types in prompt)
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

        applyTheme(palette, fontScale)
        refreshBentoStats()
    }

    private fun buildAsymmetricBentoGrid(): LinearLayout {
        val gap = context.dp(10)
        val container = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            setPadding(0, context.dp(2), 0, context.dp(12))
        }

        // ROW 1: Battery Hero (60% width) + RAM & Storage (40% width), height 156dp
        val row1 = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(156)).apply {
                bottomMargin = gap
            }
        }

        tileBattery = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(context.dp(16), context.dp(16), context.dp(16), context.dp(16))
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1.55f).apply {
                marginEnd = gap
            }
            setOnClickListener {
                try {
                    context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                    try {
                        context.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {}
                }
            }
        }
        batteryPctTv = TextView(context).apply {
            text = "--%"
            typeface = fonts.bold
            fontFeatureSettings = "tnum"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 42f)
        }
        batterySubTv = TextView(context).apply {
            text = "Baterai"
            typeface = fonts.medium
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, context.dp(4), 0, 0)
        }
        tileBattery.addView(batteryPctTv)
        tileBattery.addView(batterySubTv)

        tileMemory = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(context.dp(12), context.dp(14), context.dp(12), context.dp(14))
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1.0f)
        }
        ramLabelTv = TextView(context).apply {
            text = "RAM BEBAS"
            typeface = fonts.semiBold
            letterSpacing = 0.06f
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        ramValTv = TextView(context).apply {
            text = "-- GB"
            typeface = fonts.bold
            fontFeatureSettings = "tnum"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setPadding(0, context.dp(4), 0, 0)
        }
        ramTotalTv = TextView(context).apply {
            text = "/ 4 GB"
            typeface = fonts.regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        storageTv = TextView(context).apply {
            text = "-- GB bebas"
            typeface = fonts.medium
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(0, context.dp(14), 0, 0)
        }
        tileMemory.addView(ramLabelTv)
        tileMemory.addView(ramValTv)
        tileMemory.addView(ramTotalTv)
        tileMemory.addView(storageTv)

        row1.addView(tileBattery)
        row1.addView(tileMemory)
        container.addView(row1)

        // ROW 2: Top 4 Frequent Apps 2x2 (44% width) + Quick Scratchpad Note (56% width), height 138dp
        val row2 = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(138)).apply {
                bottomMargin = gap
            }
        }

        tileTopApps = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1.0f).apply {
                marginEnd = gap
            }
        }
        topAppIcons.clear()
        for (r in 0..1) {
            val iconRow = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            }
            for (c in 0..1) {
                val iv = ImageView(context).apply {
                    layoutParams = LayoutParams(context.dp(38), context.dp(38)).apply {
                        marginStart = context.dp(8)
                        marginEnd = context.dp(8)
                    }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    applyBorderlessRipple()
                }
                topAppIcons.add(iv)
                iconRow.addView(iv)
            }
            tileTopApps.addView(iconRow)
        }

        tileNote = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(context.dp(16), context.dp(14), context.dp(16), context.dp(14))
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1.32f)
            setOnClickListener { openQuickNoteDialog() }
        }
        noteHeaderTv = TextView(context).apply {
            text = "Catatan"
            typeface = fonts.bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        }
        noteBodyTv = TextView(context).apply {
            text = "Ketuk untuk catat cepat..."
            typeface = fonts.regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, context.dp(6), 0, 0)
        }
        tileNote.addView(noteHeaderTv)
        tileNote.addView(noteBodyTv)

        row2.addView(tileTopApps)
        row2.addView(tileNote)
        container.addView(row2)

        // ROW 3: Day Progress Strip (64% width) + Last Calc Result (36% width), height 78dp
        val row3 = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(78))
        }

        tileDayProgress = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(16), context.dp(12), context.dp(16), context.dp(12))
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1.75f).apply {
                marginEnd = gap
            }
        }
        dayProgressTv = TextView(context).apply {
            text = "Hari ini · 0%"
            typeface = fonts.semiBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, 0, 0, context.dp(8))
        }
        val barContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(5))
        }
        dayBarFill = View(context).apply {
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 0.5f)
        }
        dayBarTrack = View(context).apply {
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 0.5f)
        }
        barContainer.addView(dayBarFill)
        barContainer.addView(dayBarTrack)
        tileDayProgress.addView(dayProgressTv)
        tileDayProgress.addView(barContainer)

        tileLastCalc = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(context.dp(10), context.dp(10), context.dp(10), context.dp(10))
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1.0f)
            setOnClickListener {
                if (lastCalcResultText.isNotBlank()) {
                    onCopyCalcText(lastCalcResultText)
                } else {
                    inputField.setText("= ")
                    inputField.setSelection(2)
                    inputField.showKeyboard()
                }
            }
        }
        lastCalcTv = TextView(context).apply {
            text = "= 0"
            typeface = fonts.monoBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        lastCalcIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_copy)
            layoutParams = LayoutParams(context.dp(15), context.dp(15)).apply {
                marginStart = context.dp(6)
            }
        }
        tileLastCalc.addView(lastCalcTv)
        tileLastCalc.addView(lastCalcIcon)

        row3.addView(tileDayProgress)
        row3.addView(tileLastCalc)
        container.addView(row3)

        return container
    }

    private fun bentoTileDrawable(solidPastelHex: String): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = context.dp(18).toFloat()
            setColor(Color.parseColor(solidPastelHex))
        }
    }

    private fun openQuickNoteDialog() {
        val input = EditText(context).apply {
            setText(quickNoteText)
            hint = "Tulis catatan cepat (nomor resi, to-do, dll)..."
            minLines = 3
            setPadding(context.dp(20), context.dp(14), context.dp(20), context.dp(14))
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("Catatan Kilat")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val text = input.text.toString().trim()
                onSaveQuickNote(text)
            }
            .setNeutralButton("Hapus") { _, _ ->
                onSaveQuickNote("")
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private var navBarBottomPx = 0

    fun applySystemInsets(top: Int, navBottom: Int) {
        navBarBottomPx = navBottom
        setPadding(context.dp(24), top + context.dp(14), context.dp(24), navBottom + context.dp(34))
    }

    /** Pure GPU translationY shift above keyboard — ZERO requestLayout() on 3-pane root! */
    fun applyImeTranslation(imeBottomPx: Int) {
        val shift = (imeBottomPx - navBarBottomPx - context.dp(26)).coerceAtLeast(0).toFloat()
        chipsRecycler.translationY = -shift
    }

    fun applyTheme(newPalette: AdaptivePalette, newFontScale: Float) {
        palette = newPalette
        fontScale = newFontScale

        promptSign.setTextColor(palette.onSurfacePrimary)
        inputField.setTextColor(palette.onSurfacePrimary)
        inputField.setHintTextColor(palette.onSurfaceSecondary.withAlpha(0.60f))
        clearBtn.setColorFilter(palette.onSurfaceSecondary)
        cmdBtn.setColorFilter(palette.onSurfaceSecondary)
        settingsBtn.setColorFilter(palette.onSurfaceSecondary)
        promptUnderline.setBackgroundColor(palette.hairlineColor)

        // 100% opaque Solid Pastel Bento tiles (zero alpha blending overdraw, crisp dark ink)
        tileBattery.background = bentoTileDrawable("#7CD4A6")     // Emerald Mint Pastel
        tileMemory.background = bentoTileDrawable("#9FC3E8")      // Sky Blue Pastel
        tileTopApps.background = bentoTileDrawable("#C3A3EA")     // Lavender Violet Pastel
        tileNote.background = bentoTileDrawable("#E7BE73")        // Warm Amber Pastel
        tileDayProgress.background = bentoTileDrawable("#E08986") // Rose Coral Pastel
        tileLastCalc.background = bentoTileDrawable("#85D4D0")    // Teal Cyan Pastel

        val inkPrimary = Color.parseColor("#0F172A")
        val inkSecondary = Color.parseColor("#1E293B")
        batteryPctTv.setTextColor(inkPrimary)
        batterySubTv.setTextColor(inkSecondary)
        ramLabelTv.setTextColor(inkSecondary)
        ramValTv.setTextColor(inkPrimary)
        ramTotalTv.setTextColor(inkSecondary)
        storageTv.setTextColor(inkSecondary)
        noteHeaderTv.setTextColor(inkPrimary)
        noteBodyTv.setTextColor(inkSecondary)
        dayProgressTv.setTextColor(inkPrimary)
        dayBarFill.setBackgroundColor(inkPrimary)
        dayBarTrack.setBackgroundColor(inkPrimary.withAlpha(0.22f))
        lastCalcTv.setTextColor(inkPrimary)
        lastCalcIcon.setColorFilter(inkPrimary)

        if (isPaneActive) {
            resultsAdapter.notifyDataSetChanged()
            chipsAdapter.notifyDataSetChanged()
        }
    }

    fun updateBentoUserContent(note: String, lastCalc: String) {
        quickNoteText = note
        lastCalcResultText = lastCalc
        noteBodyTv.text = note.ifBlank { "Ketuk untuk catat cepat..." }
        lastCalcTv.text = if (lastCalc.isNotBlank()) "= $lastCalc" else "= hitung"
        lastCalcIcon.isVisible = lastCalc.isNotBlank()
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
                    onExecuteResult(TerminalResult.AppLaunchAction(app, app.launchCount))
                }
            }
        }
    }

    fun refreshBentoStats() {
        uiScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                var pct = -1
                var isCharging = false
                var tempC = 0
                try {
                    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                    pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
                    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                    isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                    tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10
                } catch (_: Exception) {}

                var availGb = 0.0
                var totalGb = 4.0
                var freeGb = 0.0
                try {
                    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                    val memInfo = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(memInfo)
                    availGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
                    totalGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
                    val stat = StatFs(Environment.getDataDirectory().path)
                    freeGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
                } catch (_: Exception) {}

                val cal = Calendar.getInstance()
                val minsPassed = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                val frac = (minsPassed / 1440f).coerceIn(0.01f, 0.99f)
                arrayOf(pct, isCharging, tempC, availGb, totalGb, freeGb, frac)
            }

            val pct = snapshot[0] as Int
            val isCharging = snapshot[1] as Boolean
            val tempC = snapshot[2] as Int
            val availGb = snapshot[3] as Double
            val totalGb = snapshot[4] as Double
            val freeGb = snapshot[5] as Double
            val frac = snapshot[6] as Float

            batteryPctTv.text = if (pct >= 0) "$pct%" else "--%"
            batterySubTv.text = buildString {
                append(if (isCharging) "Mengisi" else "Baterai")
                if (tempC > 0) append(" · ${tempC}°C")
            }
            ramValTv.text = String.format(Locale.US, "%.1f GB", availGb)
            ramTotalTv.text = String.format(Locale.US, "/ %.0f GB", totalGb)
            storageTv.text = String.format(Locale.US, "%.0f GB bebas", freeGb)

            val dayPct = (frac * 100).toInt()
            dayProgressTv.text = "Hari ini · $dayPct%"
            (dayBarFill.layoutParams as LayoutParams).weight = frac
            (dayBarTrack.layoutParams as LayoutParams).weight = 1f - frac
            dayBarFill.requestLayout()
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
        onExecuteResult(result)
        if (result !is TerminalResult.CalculatorResult) {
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
                                primaryTv.text = "Ketik ekspresi matematika..."
                                primaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f * fontScale)
                                primaryTv.setTextColor(palette.onSurfaceSecondary)
                                secondaryTv.isVisible = true
                                secondaryTv.text = "Contoh: = 150000 * 12% atau = (10 + 5) * 2"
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

                    is TerminalResult.AppLaunchAction -> bindAppRow(result.app, isPrimary, isInfoMode = false)
                    is TerminalResult.AppInfoAction -> bindAppRow(result.app, isPrimary, isInfoMode = true)
                }
            }

            private fun bindAppRow(app: TerminalAppItem, isPrimary: Boolean, isInfoMode: Boolean) {
                val key = "${app.packageName}/${app.activityName}"
                boundAppKey = key
                iconView.isVisible = true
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
