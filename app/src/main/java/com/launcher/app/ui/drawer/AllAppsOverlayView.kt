package com.launcher.app.ui.drawer

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.launcher.app.R
import com.launcher.app.system.AdaptivePalette
import com.launcher.app.system.IconCache
import com.launcher.app.system.InstalledApp
import com.launcher.app.ui.LauncherFonts
import com.launcher.app.ui.applyBorderlessRipple
import com.launcher.app.ui.applySelectableRipple
import com.launcher.app.ui.dp
import com.launcher.app.ui.hideKeyboard
import com.launcher.app.ui.withAlpha
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Ultra-fast solid-background All Apps Drawer:
 * - 1:1 swipe-down to close when scrolled to top
 * - Smooth thumb-following alphabet bubble popup + micro haptic tick
 * - Press Enter/Go in search bar to immediately launch top matched app
 * - Long-press to Pin/Unpin VIP, Hide App, App Info, or Uninstall
 */
class AllAppsOverlayView(
    context: Context,
    private val fonts: LauncherFonts,
    private val iconCache: IconCache,
    private val uiScope: CoroutineScope,
    private val onLaunchApp: (InstalledApp) -> Unit,
    private val onToggleVip: (InstalledApp, Boolean) -> Unit,
    private val onHideApp: (InstalledApp) -> Unit,
    private val onOpenAppInfo: (String) -> Unit,
    private val onUninstallApp: (String) -> Unit,
    private val onDismiss: () -> Unit
) : LinearLayout(context) {

    private var palette: AdaptivePalette = AdaptivePalette.DefaultDark
    private var fontScale: Float = 1.0f
    private var visibleApps: List<InstalledApp> = emptyList()
    private var currentFiltered: List<InstalledApp> = emptyList()
    private var vipPackages: Set<String> = emptySet()
    private var letterToIndex: Map<Char, Int> = emptyMap()
    private var popupVisible = false

    private val searchIcon: ImageView
    private val searchInput: EditText
    private val closeBtn: ImageButton
    private val searchUnderline: View
    private val contentBox: FrameLayout
    private val recyclerView: RecyclerView
    private val layoutManager: LinearLayoutManager
    private val adapter: DrawerAdapter
    private val alphabetIndex: FastAlphabetView
    private val letterPopup: TextView

    init {
        orientation = VERTICAL
        isClickable = true
        isFocusable = true
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        setPadding(context.dp(22), context.dp(14), context.dp(14), context.dp(12))

        val searchRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, context.dp(8), 0, context.dp(8))
        }
        searchIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_search)
            layoutParams = LayoutParams(context.dp(20), context.dp(20)).apply {
                marginEnd = context.dp(10)
            }
        }
        searchInput = EditText(context).apply {
            background = null
            typeface = fonts.medium
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            hint = "Cari aplikasi..."
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        closeBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            applyBorderlessRipple()
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LayoutParams(context.dp(36), context.dp(36))
            setOnClickListener {
                if (searchInput.text.isNotEmpty()) {
                    searchInput.setText("")
                } else {
                    closeDrawer()
                }
            }
        }
        searchRow.addView(searchIcon)
        searchRow.addView(searchInput)
        searchRow.addView(closeBtn)
        addView(searchRow)

        searchUnderline = View(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(1)).apply {
                bottomMargin = context.dp(6)
            }
        }
        addView(searchUnderline)

        contentBox = FrameLayout(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }

        layoutManager = LinearLayoutManager(context)
        adapter = DrawerAdapter()
        recyclerView = RecyclerView(context).apply {
            layoutManager = this@AllAppsOverlayView.layoutManager
            adapter = this@AllAppsOverlayView.adapter
            itemAnimator = null
            setHasFixedSize(true)
            setItemViewCacheSize(30)
            recycledViewPool.setMaxRecycledViews(0, 30)
            overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(0, context.dp(4), context.dp(28), context.dp(12))
            clipToPadding = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // Smooth thumb-following Onest Bold letter bubble next to the right-edge alphabet bar
        val bubblePx = context.dp(64)
        letterPopup = TextView(context).apply {
            typeface = fonts.bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            gravity = Gravity.CENTER
            alpha = 0f
            scaleX = 0.72f
            scaleY = 0.72f
            visibility = GONE
            layoutParams = FrameLayout.LayoutParams(bubblePx, bubblePx, Gravity.TOP or Gravity.END).apply {
                marginEnd = context.dp(42)
            }
        }

        alphabetIndex = FastAlphabetView(
            context = context,
            fonts = fonts,
            onScrubMove = { letter, touchY, letterChanged ->
                val maxY = (contentBox.height - bubblePx).coerceAtLeast(0).toFloat()
                val targetY = (touchY - bubblePx / 2f).coerceIn(0f, maxY)
                letterPopup.translationY = targetY
                letterPopup.text = letter.toString()

                if (!popupVisible) {
                    popupVisible = true
                    letterPopup.animate().cancel()
                    letterPopup.visibility = VISIBLE
                    letterPopup.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(110L)
                        .setInterpolator(DecelerateInterpolator(1.5f))
                        .start()
                }
                if (letterChanged) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    val idx = letterToIndex[letter]
                    if (idx != null) {
                        layoutManager.scrollToPositionWithOffset(idx, 0)
                    }
                }
            },
            onScrubEnd = {
                hidePopupSmoothly()
            }
        ).apply {
            layoutParams = FrameLayout.LayoutParams(
                context.dp(28),
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.END
            )
        }

        contentBox.addView(recyclerView)
        contentBox.addView(alphabetIndex)
        contentBox.addView(letterPopup)
        addView(contentBox)

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilter()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        // Press Enter/Go in search bar to immediately launch top filtered app
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                currentFiltered.firstOrNull()?.let { topApp ->
                    searchInput.hideKeyboard()
                    onLaunchApp(topApp)
                }
                true
            } else false
        }

        applyTheme(palette, fontScale)
    }

    /** Returns true when list is at the very top so ThreePaneContainer can start 1:1 swipe-down to close. */
    fun canSwipeDownToClose(): Boolean = !recyclerView.canScrollVertically(-1)

    private fun hidePopupSmoothly() {
        if (!popupVisible) return
        popupVisible = false
        letterPopup.animate().cancel()
        letterPopup.animate()
            .alpha(0f)
            .scaleX(0.72f)
            .scaleY(0.72f)
            .setDuration(120L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (!popupVisible) letterPopup.visibility = GONE
            }
            .start()
    }

    fun applySystemInsets(top: Int, bottom: Int) {
        setPadding(context.dp(22), top + context.dp(12), context.dp(12), bottom + context.dp(8))
    }

    fun applyTheme(newPalette: AdaptivePalette, newFontScale: Float) {
        palette = newPalette
        fontScale = newFontScale

        setBackgroundColor(palette.solidSurfaceColor)
        searchIcon.setColorFilter(palette.onSurfaceSecondary)
        searchInput.setTextColor(palette.onSurfacePrimary)
        searchInput.setHintTextColor(palette.onSurfaceSecondary.withAlpha(0.65f))
        closeBtn.setColorFilter(palette.onSurfacePrimary)
        searchUnderline.setBackgroundColor(palette.hairlineColor)
        alphabetIndex.setTextColor(palette.onSurfaceSecondary)

        letterPopup.setTextColor(palette.solidSurfaceColor)
        letterPopup.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(palette.onSurfacePrimary)
        }
        adapter.notifyDataSetChanged()
    }

    fun updateData(apps: List<InstalledApp>, vips: Set<String>) {
        visibleApps = apps
        vipPackages = vips
        searchInput.hint = "Cari aplikasi (${apps.size})..."
        applyFilter()
    }

    fun resetOnOpen() {
        searchInput.setText("")
        popupVisible = false
        letterPopup.visibility = GONE
        letterPopup.alpha = 0f
        layoutManager.scrollToPositionWithOffset(0, 0)
    }

    fun closeDrawer() {
        hidePopupSmoothly()
        searchInput.hideKeyboard()
        onDismiss()
    }

    private fun applyFilter() {
        val q = searchInput.text.toString().trim().lowercase()
        val filtered = if (q.isEmpty()) {
            visibleApps
        } else {
            visibleApps.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
        }
        currentFiltered = filtered
        val letters = filtered.map { it.firstLetter }.distinct().sorted()
        letterToIndex = buildMap {
            filtered.forEachIndexed { idx, app -> putIfAbsent(app.firstLetter, idx) }
        }
        alphabetIndex.setLetters(letters)
        adapter.submitList(filtered)
    }

    private inner class DrawerAdapter :
        ListAdapter<InstalledApp, DrawerAdapter.AppVH>(AppDiff) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppVH {
            val row = LinearLayout(parent.context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = parent.context.dp(48)
                setPadding(0, parent.context.dp(6), parent.context.dp(8), parent.context.dp(6))
                applySelectableRipple()
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                )
            }
            return AppVH(row)
        }

        override fun onBindViewHolder(holder: AppVH, position: Int) {
            holder.bind(getItem(position))
        }

        inner class AppVH(private val row: LinearLayout) : RecyclerView.ViewHolder(row) {
            private val iconView = ImageView(row.context).apply {
                layoutParams = LayoutParams(row.context.dp(34), row.context.dp(34)).apply {
                    marginEnd = row.context.dp(14)
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            private val labelTv = TextView(row.context).apply {
                typeface = fonts.medium
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            }
            private val pinIcon = ImageView(row.context).apply {
                setImageResource(R.drawable.ic_pin)
                layoutParams = LayoutParams(row.context.dp(16), row.context.dp(16))
                isVisible = false
            }

            private var boundKey: String = ""

            init {
                row.addView(iconView)
                row.addView(labelTv)
                row.addView(pinIcon)
            }

            fun bind(app: InstalledApp) {
                val key = "${app.packageName}/${app.activityName}"
                boundKey = key
                val isVip = vipPackages.contains(app.packageName)

                labelTv.text = app.label
                labelTv.setTextColor(palette.onSurfacePrimary)
                labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f * fontScale)

                pinIcon.isVisible = isVip
                pinIcon.setColorFilter(palette.accentColor)

                val cached = iconCache.getCached(app.packageName, app.activityName)
                if (cached != null) {
                    iconView.setImageBitmap(cached)
                } else {
                    iconView.setImageDrawable(null)
                    uiScope.launch {
                        val bmp = iconCache.loadIcon(app.packageName, app.activityName)
                        if (bmp != null && boundKey == key) {
                            iconView.setImageBitmap(bmp)
                        }
                    }
                }

                row.setOnClickListener {
                    searchInput.hideKeyboard()
                    onLaunchApp(app)
                }
                row.setOnLongClickListener { view ->
                    val popup = PopupMenu(context, view)
                    popup.menu.add(0, 1, 0, if (isVip) "Hapus dari VIP" else "Sematkan ke VIP")
                    popup.menu.add(0, 2, 1, "Sembunyikan Aplikasi")
                    popup.menu.add(0, 3, 2, "Info Aplikasi")
                    popup.menu.add(0, 4, 3, "Uninstall")
                    popup.setOnMenuItemClickListener { item ->
                        when (item.itemId) {
                            1 -> onToggleVip(app, !isVip)
                            2 -> onHideApp(app)
                            3 -> onOpenAppInfo(app.packageName)
                            4 -> onUninstallApp(app.packageName)
                        }
                        true
                    }
                    popup.show()
                    true
                }
            }
        }
    }

    private object AppDiff : DiffUtil.ItemCallback<InstalledApp>() {
        override fun areItemsTheSame(a: InstalledApp, b: InstalledApp) =
            a.packageName == b.packageName && a.activityName == b.activityName
        override fun areContentsTheSame(a: InstalledApp, b: InstalledApp) = a == b
    }
}

private class FastAlphabetView(
    context: Context,
    private val fonts: LauncherFonts,
    private val onScrubMove: (letter: Char, touchY: Float, letterChanged: Boolean) -> Unit,
    private val onScrubEnd: () -> Unit
) : LinearLayout(context) {

    private var letters: List<Char> = emptyList()
    private var textColorInt: Int = 0xFFCBD5E1.toInt()
    private var lastLetter: Char? = null

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(0, context.dp(6), 0, context.dp(6))
    }

    fun setTextColor(color: Int) {
        textColorInt = color
        for (i in 0 until childCount) {
            (getChildAt(i) as? TextView)?.setTextColor(color)
        }
    }

    fun setLetters(newLetters: List<Char>) {
        if (letters == newLetters) return
        letters = newLetters
        removeAllViews()
        letters.forEach { ch ->
            addView(TextView(context).apply {
                text = ch.toString()
                typeface = fonts.semiBold
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(textColorInt)
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            })
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (letters.isEmpty() || height <= 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val clampedY = event.y.coerceIn(0f, height.toFloat())
                val idx = ((clampedY / height) * letters.size).toInt().coerceIn(0, letters.lastIndex)
                val letter = letters[idx]
                val changed = letter != lastLetter || event.actionMasked == MotionEvent.ACTION_DOWN
                lastLetter = letter
                onScrubMove(letter, clampedY, changed)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                lastLetter = null
                onScrubEnd()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
