package com.launcher.app.ui.home

import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextClock
import android.widget.TextView
import androidx.core.view.isVisible
import com.launcher.app.R
import com.launcher.app.data.repository.VipAppDisplay
import com.launcher.app.system.ActiveMediaState
import com.launcher.app.system.AdaptivePalette
import com.launcher.app.system.IconCache
import com.launcher.app.system.LauncherNotification
import com.launcher.app.ui.LauncherFonts
import com.launcher.app.ui.applyBorderlessRipple
import com.launcher.app.ui.applySelectableRipple
import com.launcher.app.ui.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomePaneView(
    context: Context,
    private val fonts: LauncherFonts,
    private val iconCache: IconCache,
    private val uiScope: CoroutineScope,
    private val onClockClick: () -> Unit,
    private val onDateClick: () -> Unit,
    private val onLaunchApp: (String, String) -> Unit,
    private val onOpenNotification: (LauncherNotification) -> Unit,
    private val onMoveVip: (String, Boolean) -> Unit,
    private val onRemoveVip: (String) -> Unit,
    private val onOpenAppInfo: (String) -> Unit,
    private val onOpenAllApps: () -> Unit,
    private val onMediaTogglePlayPause: () -> Unit,
    private val onMediaSkipNext: () -> Unit,
    private val onMediaOpenApp: () -> Unit
) : FrameLayout(context) {

    private val rootColumn: LinearLayout
    private val clockView: TextClock
    private val dateView: TextView
    private val mediaRow: LinearLayout
    private val mediaIcon: ImageView
    private val mediaTitle: TextView
    private val mediaPlayBtn: ImageButton
    private val mediaNextBtn: ImageButton
    private val vipContainer: LinearLayout
    private val emptyStateBox: LinearLayout
    private val emptyTitle: TextView
    private val emptySubtitle: TextView
    private val emptyAction: TextView

    private var currentPalette: AdaptivePalette = AdaptivePalette.DefaultDark
    private var currentFontScale: Float = 1.0f
    private var currentShowIcons: Boolean = true
    private var currentVips: List<VipAppDisplay> = emptyList()
    private var currentInboxByPkg: Map<String, List<LauncherNotification>> = emptyMap()
    private var lastRenderSignature: Int = 0

    init {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)

        rootColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            setPadding(context.dp(28), context.dp(20), context.dp(28), context.dp(34))
        }

        val topHeader = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = context.dp(32)
            }
        }

        clockView = TextClock(context).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            typeface = fonts.bold
            fontFeatureSettings = "tnum"
            includeFontPadding = false
            letterSpacing = -0.03f
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 62f)
            setOnClickListener { onClockClick() }
        }

        dateView = TextView(context).apply {
            typeface = fonts.medium
            letterSpacing = 0.08f
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(context.dp(2), context.dp(2), 0, 0)
            setOnClickListener { onDateClick() }
        }
        refreshDate()

        topHeader.addView(clockView)
        topHeader.addView(dateView)
        rootColumn.addView(topHeader)

        rootColumn.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        })

        val bottomZone = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        mediaRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isVisible = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = context.dp(10)
            }
            setPadding(0, context.dp(4), 0, context.dp(4))
            applySelectableRipple()
            setOnClickListener { onMediaOpenApp() }
        }
        mediaIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_music)
            layoutParams = LinearLayout.LayoutParams(context.dp(18), context.dp(18)).apply {
                marginEnd = context.dp(8)
            }
        }
        mediaTitle = TextView(context).apply {
            typeface = fonts.semiBold
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        mediaPlayBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_play)
            applyBorderlessRipple()
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LinearLayout.LayoutParams(context.dp(36), context.dp(36))
            setOnClickListener { onMediaTogglePlayPause() }
        }
        mediaNextBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_skip_next)
            applyBorderlessRipple()
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LinearLayout.LayoutParams(context.dp(36), context.dp(36))
            setOnClickListener { onMediaSkipNext() }
        }
        mediaRow.addView(mediaIcon)
        mediaRow.addView(mediaTitle)
        mediaRow.addView(mediaPlayBtn)
        mediaRow.addView(mediaNextBtn)
        bottomZone.addView(mediaRow)

        emptyStateBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, context.dp(8), 0, context.dp(8))
        }
        emptyTitle = TextView(context).apply {
            text = "Belum ada aplikasi favorit"
            typeface = fonts.semiBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        }
        emptySubtitle = TextView(context).apply {
            text = "Geser ke atas lalu tekan lama aplikasi untuk menyematkan ke Home."
            typeface = fonts.regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, context.dp(4), 0, context.dp(8))
        }
        emptyAction = TextView(context).apply {
            text = "Buka Semua Aplikasi →"
            typeface = fonts.semiBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setPadding(0, context.dp(4), context.dp(12), context.dp(4))
            applySelectableRipple()
            setOnClickListener { onOpenAllApps() }
        }
        emptyStateBox.addView(emptyTitle)
        emptyStateBox.addView(emptySubtitle)
        emptyStateBox.addView(emptyAction)
        bottomZone.addView(emptyStateBox)

        vipContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        bottomZone.addView(vipContainer)

        rootColumn.addView(bottomZone)
        addView(rootColumn)

        applyTheme(currentPalette, currentFontScale)
    }

    fun applySystemInsets(top: Int, bottom: Int) {
        rootColumn.setPadding(
            context.dp(28),
            top + context.dp(20),
            context.dp(28),
            bottom + context.dp(34)
        )
    }

    fun refreshDate() {
        dateView.text = SimpleDateFormat("EEEE · d MMM", Locale("id", "ID"))
            .format(Date())
            .uppercase()
    }

    fun applyTheme(palette: AdaptivePalette, fontScale: Float) {
        if (currentPalette == palette && currentFontScale == fontScale && lastRenderSignature != 0) return
        currentPalette = palette
        currentFontScale = fontScale

        clockView.setTextColor(palette.onSurfacePrimary)
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 62f * fontScale)
        dateView.setTextColor(palette.onSurfaceSecondary)
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * fontScale)

        mediaIcon.setColorFilter(palette.onSurfacePrimary)
        mediaTitle.setTextColor(palette.onSurfacePrimary)
        mediaTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f * fontScale)
        mediaPlayBtn.setColorFilter(palette.onSurfacePrimary)
        mediaNextBtn.setColorFilter(palette.onSurfacePrimary)

        emptyTitle.setTextColor(palette.onSurfacePrimary)
        emptySubtitle.setTextColor(palette.onSurfaceSecondary)
        emptyAction.setTextColor(palette.accentColor)

        renderVipApps(force = true)
    }

    fun updateMedia(media: ActiveMediaState?) {
        if (media == null) {
            mediaRow.isVisible = false
            return
        }
        mediaRow.isVisible = true
        mediaTitle.text = if (media.artist.isNotBlank()) {
            "${media.title} — ${media.artist}"
        } else {
            media.title
        }
        mediaPlayBtn.setImageResource(if (media.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
    }

    fun updateVipAndNotifications(
        vips: List<VipAppDisplay>,
        inboxByPkg: Map<String, List<LauncherNotification>>,
        showIcons: Boolean
    ) {
        currentVips = vips
        currentInboxByPkg = inboxByPkg
        currentShowIcons = showIcons
        renderVipApps(force = false)
    }

    private fun renderVipApps(force: Boolean) {
        val sig = buildList {
            add(currentShowIcons)
            add(currentPalette)
            add(currentFontScale)
            currentVips.forEach { vip ->
                add(vip)
                val latest = currentInboxByPkg[vip.packageName]?.firstOrNull()
                add(latest?.key)
                add(latest?.title)
                add(latest?.text)
                add(currentInboxByPkg[vip.packageName]?.size ?: 0)
            }
        }.hashCode()
        if (!force && sig == lastRenderSignature) return
        lastRenderSignature = sig

        emptyStateBox.isVisible = currentVips.isEmpty()
        vipContainer.isVisible = currentVips.isNotEmpty()
        vipContainer.removeAllViews()

        currentVips.forEachIndexed { index, vip ->
            val pkgNotifs = currentInboxByPkg[vip.packageName].orEmpty()
            val latest = pkgNotifs.firstOrNull()

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = context.dp(48)
                setPadding(0, context.dp(6), 0, context.dp(6))
                applySelectableRipple()
                setOnClickListener { onLaunchApp(vip.packageName, vip.activityName) }
                setOnLongClickListener { view ->
                    val popup = PopupMenu(context, view)
                    if (index > 0) popup.menu.add(0, 1, 0, "Pindah ke Atas")
                    if (index < currentVips.lastIndex) popup.menu.add(0, 2, 1, "Pindah ke Bawah")
                    popup.menu.add(0, 3, 2, "Hapus dari VIP")
                    popup.menu.add(0, 4, 3, "Info Aplikasi")
                    popup.setOnMenuItemClickListener { item ->
                        when (item.itemId) {
                            1 -> onMoveVip(vip.packageName, true)
                            2 -> onMoveVip(vip.packageName, false)
                            3 -> onRemoveVip(vip.packageName)
                            4 -> onOpenAppInfo(vip.packageName)
                        }
                        true
                    }
                    popup.show()
                    true
                }
            }

            if (currentShowIcons) {
                val iconView = ImageView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(context.dp(34), context.dp(34)).apply {
                        marginEnd = context.dp(14)
                    }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                val cached = iconCache.getCached(vip.packageName, vip.activityName)
                if (cached != null) {
                    iconView.setImageBitmap(cached)
                } else {
                    uiScope.launch {
                        val bmp = iconCache.loadIcon(vip.packageName, vip.activityName)
                        if (bmp != null) iconView.setImageBitmap(bmp)
                    }
                }
                row.addView(iconView)
            }

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val titleRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val labelTv = TextView(context).apply {
                text = vip.label
                typeface = fonts.semiBold
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f * currentFontScale)
                setTextColor(currentPalette.onSurfacePrimary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            titleRow.addView(labelTv)

            if (pkgNotifs.size > 1) {
                val countTv = TextView(context).apply {
                    text = "${pkgNotifs.size}"
                    typeface = fonts.medium
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * currentFontScale)
                    setTextColor(currentPalette.onSurfaceSecondary)
                    setPadding(context.dp(8), 0, 0, 0)
                }
                titleRow.addView(countTv)
            }
            textCol.addView(titleRow)

            if (latest != null) {
                val preview = buildString {
                    if (latest.title.isNotBlank() && !latest.title.equals(vip.label, ignoreCase = true)) {
                        append(latest.title)
                        if (latest.text.isNotBlank()) append(" · ")
                    }
                    append(latest.text)
                }.ifBlank { latest.title }

                val previewTv = TextView(context).apply {
                    text = preview
                    typeface = fonts.regular
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * currentFontScale)
                    setTextColor(currentPalette.onSurfaceSecondary)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, context.dp(1), 0, 0)
                    setOnClickListener { onOpenNotification(latest) }
                }
                textCol.addView(previewTv)
            }

            row.addView(textCol)
            vipContainer.addView(row)
        }
    }
}
