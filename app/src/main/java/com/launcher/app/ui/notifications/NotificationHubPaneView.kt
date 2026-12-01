package com.launcher.app.ui.notifications

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.Settings
import android.text.TextUtils
import android.text.format.DateUtils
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
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.launcher.app.R
import com.launcher.app.data.prefs.BentoThemeStyle
import com.launcher.app.system.AdaptivePalette
import com.launcher.app.system.LauncherNotification
import com.launcher.app.system.NotificationActionInfo
import com.launcher.app.ui.LauncherFonts
import com.launcher.app.ui.applyBorderlessRipple
import com.launcher.app.ui.applySelectableRipple
import com.launcher.app.ui.dp
import com.launcher.app.ui.hideKeyboard
import com.launcher.app.ui.withAlpha

class NotificationHubPaneView(
    context: Context,
    private val fonts: LauncherFonts,
    private val onOpenNotificationAccess: () -> Unit,
    private val onOpenNotification: (LauncherNotification) -> Unit,
    private val onTriggerNotificationAction: (NotificationActionInfo) -> Unit,
    private val onDismissNotification: (String) -> Unit,
    private val onSendInlineReply: (LauncherNotification, String) -> Unit,
    private val onRequestFilterRule: (LauncherNotification) -> Unit,
    private val onOpenManageRules: () -> Unit,
    private val onOpenSettings: () -> Unit
) : LinearLayout(context) {

    private var selectedTab = 0 // 0 = Inbox, 1 = Muted, 2 = Action Center (Bento Grid)
    private var isConnected = false
    private var inboxList: List<LauncherNotification> = emptyList()
    private var mutedList: List<LauncherNotification> = emptyList()
    private var palette: AdaptivePalette = AdaptivePalette.DefaultDark
    private var bentoThemeStyle: BentoThemeStyle = BentoThemeStyle.SOLID_PASTEL
    private var fontScale: Float = 1.0f
    private var torchEnabled = false

    private val inboxTabLabel: TextView
    private val inboxTabCount: TextView
    private val slash1View: TextView
    private val mutedTabLabel: TextView
    private val mutedTabCount: TextView
    private val slash2View: TextView
    private val actionTabLabel: TextView
    private val filterBtn: ImageButton
    private val settingsBtn: ImageButton
    private val headerDivider: View

    private val permissionBox: LinearLayout
    private val permTitle: TextView
    private val permDesc: TextView
    private val permAction: TextView
    private val emptyText: TextView
    private val recyclerView: RecyclerView
    private val adapter: NotificationAdapter
    private val actionCenterScroll: ScrollView
    private val actionCenterContainer: LinearLayout

    init {
        orientation = VERTICAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        setPadding(context.dp(24), context.dp(18), context.dp(24), context.dp(34))

        // Option 1 Editorial Slash Header: "Inbox 3 / Muted 2 / Action"
        val headerRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(14)
                bottomMargin = context.dp(12)
            }
        }

        val tabsGroup = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }

        val inboxGroup = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            applySelectableRipple()
            setOnClickListener {
                selectedTab = 0
                refreshDisplayedList()
            }
        }
        inboxTabLabel = TextView(context).apply {
            text = "Inbox"
            typeface = fonts.bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19.5f)
        }
        inboxTabCount = TextView(context).apply {
            text = "0"
            typeface = fonts.medium
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(context.dp(5), 0, 0, 0)
        }
        inboxGroup.addView(inboxTabLabel)
        inboxGroup.addView(inboxTabCount)

        slash1View = TextView(context).apply {
            text = "/"
            typeface = fonts.regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setPadding(context.dp(8), 0, context.dp(8), 0)
        }

        val mutedGroup = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            applySelectableRipple()
            setOnClickListener {
                selectedTab = 1
                refreshDisplayedList()
            }
        }
        mutedTabLabel = TextView(context).apply {
            text = "Muted"
            typeface = fonts.bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19.5f)
        }
        mutedTabCount = TextView(context).apply {
            text = "0"
            typeface = fonts.medium
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(context.dp(5), 0, 0, 0)
        }
        mutedGroup.addView(mutedTabLabel)
        mutedGroup.addView(mutedTabCount)

        slash2View = TextView(context).apply {
            text = "/"
            typeface = fonts.regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setPadding(context.dp(8), 0, context.dp(8), 0)
        }

        actionTabLabel = TextView(context).apply {
            text = "Action"
            typeface = fonts.bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19.5f)
            applySelectableRipple()
            setOnClickListener {
                selectedTab = 2
                refreshDisplayedList()
            }
        }

        tabsGroup.addView(inboxGroup)
        tabsGroup.addView(slash1View)
        tabsGroup.addView(mutedGroup)
        tabsGroup.addView(slash2View)
        tabsGroup.addView(actionTabLabel)

        filterBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_filter)
            applyBorderlessRipple()
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LayoutParams(context.dp(36), context.dp(36))
            setOnClickListener { onOpenManageRules() }
        }
        settingsBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_settings)
            applyBorderlessRipple()
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LayoutParams(context.dp(36), context.dp(36))
            setOnClickListener { onOpenSettings() }
        }

        headerRow.addView(tabsGroup)
        headerRow.addView(filterBtn)
        headerRow.addView(settingsBtn)
        addView(headerRow)

        headerDivider = View(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(1))
        }
        addView(headerDivider)

        permissionBox = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(0, context.dp(18), 0, context.dp(12))
            isVisible = false
        }
        permTitle = TextView(context).apply {
            text = "Akses Notifikasi belum aktif"
            typeface = fonts.semiBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        }
        permDesc = TextView(context).apply {
            text = "Aktifkan Akses Notifikasi agar Inbox, Balas Cepat, Filter Notifikasi Bandel, dan Media Pill berjalan otomatis."
            typeface = fonts.regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, context.dp(6), 0, context.dp(12))
        }
        permAction = TextView(context).apply {
            text = "Buka Akses Notifikasi →"
            typeface = fonts.semiBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            applySelectableRipple()
            setOnClickListener { onOpenNotificationAccess() }
        }
        permissionBox.addView(permTitle)
        permissionBox.addView(permDesc)
        permissionBox.addView(permAction)
        addView(permissionBox)

        emptyText = TextView(context).apply {
            typeface = fonts.medium
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, context.dp(24), 0, 0)
            isVisible = false
        }
        addView(emptyText)

        adapter = NotificationAdapter()
        recyclerView = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@NotificationHubPaneView.adapter
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val trashIcon: Drawable? = ContextCompat.getDrawable(context, R.drawable.ic_delete)
        val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

            override fun getSwipeDirs(rv: RecyclerView, vh: RecyclerView.ViewHolder): Int {
                val pos = vh.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return 0
                val item = adapter.currentList.getOrNull(pos) ?: return 0
                return if (item.isOngoing) 0 else ItemTouchHelper.LEFT
            }

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val pos = vh.bindingAdapterPosition
                val item = adapter.currentList.getOrNull(pos) ?: return
                onDismissNotification(item.key)
            }

            override fun onChildDraw(
                c: Canvas,
                rv: RecyclerView,
                vh: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                super.onChildDraw(c, rv, vh, dX, dY, actionState, isCurrentlyActive)
                if (dX < -24f && trashIcon != null) {
                    val itemView = vh.itemView
                    val size = context.dp(22)
                    val top = itemView.top + (itemView.height - size) / 2
                    val right = itemView.right - context.dp(16)
                    val left = right - size
                    trashIcon.setTint(palette.onSurfacePrimary)
                    trashIcon.setBounds(left, top, right, top + size)
                    trashIcon.draw(c)
                }
            }
        })
        touchHelper.attachToRecyclerView(recyclerView)
        addView(recyclerView)

        // Tab 3: Asymmetric Bento Grid Action Center
        actionCenterContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(0, context.dp(12), 0, context.dp(16))
        }
        actionCenterScroll = ScrollView(context).apply {
            isVisible = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            addView(actionCenterContainer)
        }
        addView(actionCenterScroll)

        applyTheme(palette, fontScale, bentoThemeStyle)
    }

    fun applySystemInsets(top: Int, bottom: Int) {
        setPadding(context.dp(24), top + context.dp(14), context.dp(24), bottom + context.dp(34))
    }

    fun applyTheme(newPalette: AdaptivePalette, newFontScale: Float, newBentoStyle: BentoThemeStyle) {
        palette = newPalette
        fontScale = newFontScale
        bentoThemeStyle = newBentoStyle

        val slashColor = palette.onSurfaceSecondary.withAlpha(0.40f)
        slash1View.setTextColor(slashColor)
        slash2View.setTextColor(slashColor)
        filterBtn.setColorFilter(palette.onSurfaceSecondary)
        settingsBtn.setColorFilter(palette.onSurfaceSecondary)
        headerDivider.setBackgroundColor(palette.hairlineColor)

        permTitle.setTextColor(palette.onSurfacePrimary)
        permDesc.setTextColor(palette.onSurfaceSecondary)
        permAction.setTextColor(palette.accentColor)
        emptyText.setTextColor(palette.onSurfaceSecondary)

        updateTabVisuals()
        if (selectedTab == 2) rebuildActionCenterBento()
        if (adapter.itemCount > 0) adapter.notifyItemRangeChanged(0, adapter.itemCount, "theme")
    }

    fun updateState(connected: Boolean, inbox: List<LauncherNotification>, muted: List<LauncherNotification>) {
        isConnected = connected
        inboxList = inbox
        mutedList = muted
        inboxTabCount.text = "${inbox.size}"
        mutedTabCount.text = "${muted.size}"
        refreshDisplayedList()
    }

    private fun updateTabVisuals() {
        val activeColor = palette.onSurfacePrimary
        val inactiveColor = palette.onSurfaceSecondary.withAlpha(0.50f)

        inboxTabLabel.setTextColor(if (selectedTab == 0) activeColor else inactiveColor)
        inboxTabCount.setTextColor(if (selectedTab == 0) palette.onSurfaceSecondary else inactiveColor)
        mutedTabLabel.setTextColor(if (selectedTab == 1) activeColor else inactiveColor)
        mutedTabCount.setTextColor(if (selectedTab == 1) palette.onSurfaceSecondary else inactiveColor)
        actionTabLabel.setTextColor(if (selectedTab == 2) activeColor else inactiveColor)
    }

    private fun refreshDisplayedList() {
        updateTabVisuals()
        if (selectedTab == 2) {
            permissionBox.isVisible = false
            emptyText.isVisible = false
            recyclerView.isVisible = false
            actionCenterScroll.isVisible = true
            rebuildActionCenterBento()
            return
        }
        actionCenterScroll.isVisible = false
        if (!isConnected) {
            permissionBox.isVisible = true
            emptyText.isVisible = false
            recyclerView.isVisible = false
            return
        }
        permissionBox.isVisible = false
        val target = if (selectedTab == 0) inboxList else mutedList
        if (target.isEmpty()) {
            emptyText.isVisible = true
            emptyText.text = if (selectedTab == 0) {
                "Inbox bersih — tidak ada notifikasi baru."
            } else {
                "Belum ada notifikasi di Muted."
            }
            recyclerView.isVisible = false
        } else {
            emptyText.isVisible = false
            recyclerView.isVisible = true
            adapter.submitList(target)
        }
    }

    private fun styledBentoDrawable(pastelHex: String, activeBoost: Boolean = false): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = context.dp(18).toFloat()
            when (bentoThemeStyle) {
                BentoThemeStyle.SOLID_PASTEL -> {
                    val c = Color.parseColor(pastelHex)
                    setColor(if (activeBoost) c else c)
                }
                BentoThemeStyle.MONOCHROME -> {
                    val base = if (palette.isDarkWallpaper) Color.parseColor("#1E2430") else Color.parseColor("#E2E8F0")
                    setColor(if (activeBoost) palette.onSurfacePrimary else base)
                }
                BentoThemeStyle.TRANSLUCENT -> {
                    val c = Color.parseColor(pastelHex)
                    setColor(c.withAlpha(if (activeBoost) 0.30f else 0.16f))
                    setStroke(context.dp(1), c.withAlpha(0.32f))
                }
            }
        }
    }

    private fun tileInkPrimary(activeBoost: Boolean = false): Int = when (bentoThemeStyle) {
        BentoThemeStyle.SOLID_PASTEL -> Color.parseColor("#0F172A")
        BentoThemeStyle.MONOCHROME -> if (activeBoost) palette.solidSurfaceColor else palette.onSurfacePrimary
        BentoThemeStyle.TRANSLUCENT -> palette.onSurfacePrimary
    }

    private fun tileInkSecondary(activeBoost: Boolean = false): Int = when (bentoThemeStyle) {
        BentoThemeStyle.SOLID_PASTEL -> Color.parseColor("#1E293B")
        BentoThemeStyle.MONOCHROME -> if (activeBoost) palette.solidSurfaceColor.withAlpha(0.8f) else palette.onSurfaceSecondary
        BentoThemeStyle.TRANSLUCENT -> palette.onSurfaceSecondary
    }

    private fun makeActionTile(
        title: String,
        subtitle: String,
        pastelHex: String,
        weight: Float,
        endMarginPx: Int,
        activeBoost: Boolean = false,
        onClick: () -> Unit
    ): LinearLayout = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(16), context.dp(14), context.dp(16), context.dp(14))
        background = styledBentoDrawable(pastelHex, activeBoost)
        layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, weight).apply {
            marginEnd = endMarginPx
        }
        setOnClickListener { onClick() }

        addView(TextView(context).apply {
            text = title
            typeface = fonts.bold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * fontScale)
            setTextColor(tileInkPrimary(activeBoost))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        addView(TextView(context).apply {
            text = subtitle
            typeface = fonts.medium
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * fontScale)
            setTextColor(tileInkSecondary(activeBoost))
            setPadding(0, context.dp(3), 0, 0)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
    }

    private fun rebuildActionCenterBento() {
        actionCenterContainer.removeAllViews()
        val gap = context.dp(10)

        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val ringerLabel = when (am?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "Senyap"
            AudioManager.RINGER_MODE_VIBRATE -> "Getar"
            else -> "Normal"
        }
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val batteryPct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

        // Row 1: Flashlight Hero (1.45f) + Ringer Mode Cycle (1.0f), height 118dp
        val row1 = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(118)).apply {
                bottomMargin = gap
            }
        }
        lateinit var torchTile: LinearLayout
        torchTile = makeActionTile(
            title = if (torchEnabled) "Senter · AKTIF" else "Senter",
            subtitle = if (torchEnabled) "Ketuk untuk matikan" else "Ketuk untuk nyalakan",
            pastelHex = "#E7BE73",
            weight = 1.45f,
            endMarginPx = gap,
            activeBoost = torchEnabled
        ) {
            toggleTorch()
            (torchTile.getChildAt(0) as? TextView)?.apply {
                text = if (torchEnabled) "Senter · AKTIF" else "Senter"
                setTextColor(tileInkPrimary(torchEnabled))
            }
            (torchTile.getChildAt(1) as? TextView)?.apply {
                text = if (torchEnabled) "Ketuk untuk matikan" else "Ketuk untuk nyalakan"
                setTextColor(tileInkSecondary(torchEnabled))
            }
            torchTile.background = styledBentoDrawable("#E7BE73", torchEnabled)
        }
        row1.addView(torchTile)

        lateinit var ringerTile: LinearLayout
        ringerTile = makeActionTile(
            title = ringerLabel,
            subtitle = "Ganti mode suara",
            pastelHex = "#C3A3EA",
            weight = 1.0f,
            endMarginPx = 0
        ) {
            cycleRingerMode()
            val curAm = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val nextLabel = when (curAm?.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> "Senyap"
                AudioManager.RINGER_MODE_VIBRATE -> "Getar"
                else -> "Normal"
            }
            (ringerTile.getChildAt(0) as? TextView)?.text = nextLabel
        }
        row1.addView(ringerTile)
        actionCenterContainer.addView(row1)

        // Row 2: Wi-Fi Panel (1.0f) + Volume Panel (1.35f), height 100dp
        val row2 = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(100)).apply {
                bottomMargin = gap
            }
        }
        row2.addView(makeActionTile(
            title = "Internet",
            subtitle = "Wi-Fi & Data",
            pastelHex = "#9FC3E8",
            weight = 1.0f,
            endMarginPx = gap
        ) {
            openIntentSafe(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) {
                openIntentSafe(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
        })
        row2.addView(makeActionTile(
            title = "Volume & Audio",
            subtitle = "Media, dering, alarm",
            pastelHex = "#7CD4A6",
            weight = 1.35f,
            endMarginPx = 0
        ) {
            openIntentSafe(Intent(Settings.Panel.ACTION_VOLUME)) {
                openIntentSafe(Intent(Settings.ACTION_SOUND_SETTINGS))
            }
        })
        actionCenterContainer.addView(row2)

        // Row 3: Display & Brightness (1.4f) + Bluetooth (1.0f), height 96dp
        val row3 = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(96)).apply {
                bottomMargin = gap
            }
        }
        row3.addView(makeActionTile(
            title = "Kecerahan & Layar",
            subtitle = "Atur cahaya & 120Hz",
            pastelHex = "#85D4D0",
            weight = 1.4f,
            endMarginPx = gap
        ) {
            openIntentSafe(Intent(Settings.ACTION_DISPLAY_SETTINGS))
        })
        row3.addView(makeActionTile(
            title = "Bluetooth",
            subtitle = "Perangkat",
            pastelHex = "#E08986",
            weight = 1.0f,
            endMarginPx = 0
        ) {
            openIntentSafe(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        })
        actionCenterContainer.addView(row3)

        // Row 4: Timer/Alarm (1.0f) + Battery/Launcher Settings (1.35f), height 88dp
        val row4 = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(88))
        }
        row4.addView(makeActionTile(
            title = "Timer",
            subtitle = "Alarm cepat",
            pastelHex = "#E7BE73",
            weight = 1.0f,
            endMarginPx = gap
        ) {
            openIntentSafe(Intent(AlarmClock.ACTION_SHOW_TIMERS)) {
                openIntentSafe(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            }
        })
        row4.addView(makeActionTile(
            title = "Baterai" + if (batteryPct >= 0) " $batteryPct%" else "",
            subtitle = "Pengaturan daya",
            pastelHex = "#9FC3E8",
            weight = 1.35f,
            endMarginPx = 0
        ) {
            openIntentSafe(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) {
                openIntentSafe(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            }
        })
        actionCenterContainer.addView(row4)
    }

    private fun cycleRingerMode() {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val next = when (am.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_NORMAL
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            am.ringerMode = next
        } catch (_: Exception) {
            openIntentSafe(Intent(Settings.Panel.ACTION_VOLUME))
        }
    }

    private fun toggleTorch() {
        try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            torchEnabled = !torchEnabled
            cm.setTorchMode(cameraId, torchEnabled)
        } catch (_: Exception) {}
    }

    private fun openIntentSafe(intent: Intent, fallback: (() -> Unit)? = null) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: Exception) {
            fallback?.invoke()
        }
    }

    private inner class NotificationAdapter :
        ListAdapter<LauncherNotification, NotificationAdapter.NotifVH>(NotifDiff) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NotifVH {
            val container = LinearLayout(parent.context).apply {
                orientation = VERTICAL
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                )
            }
            return NotifVH(container)
        }

        override fun onBindViewHolder(holder: NotifVH, position: Int) {
            holder.bind(getItem(position), position < itemCount - 1)
        }

        inner class NotifVH(root: LinearLayout) : RecyclerView.ViewHolder(root) {
            private val contentArea: LinearLayout
            private val metaTv: TextView
            private val muteBtn: ImageButton
            private val titleTv: TextView
            private val bodyTv: TextView
            private val actionsRow: LinearLayout
            private val replyBox: LinearLayout
            private val replyInput: EditText
            private val replySendBtn: ImageButton
            private val replyUnderline: View
            private val divider: View

            init {
                contentArea = LinearLayout(root.context).apply {
                    orientation = VERTICAL
                    setPadding(0, root.context.dp(12), 0, context.dp(12))
                    applySelectableRipple()
                }

                val metaRow = LinearLayout(root.context).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                metaTv = TextView(root.context).apply {
                    typeface = fonts.medium
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                }
                muteBtn = ImageButton(root.context).apply {
                    setImageResource(R.drawable.ic_mute)
                    applyBorderlessRipple()
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(root.context.dp(9), root.context.dp(9), root.context.dp(9), root.context.dp(9))
                    layoutParams = LayoutParams(root.context.dp(40), root.context.dp(40))
                }
                metaRow.addView(metaTv)
                metaRow.addView(muteBtn)

                titleTv = TextView(root.context).apply {
                    typeface = fonts.semiBold
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, root.context.dp(2), 0, 0)
                }
                bodyTv = TextView(root.context).apply {
                    typeface = fonts.regular
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, root.context.dp(2), 0, 0)
                }

                // Full Notification Actions Row (Balas + all OS Notification.Actions)
                actionsRow = LinearLayout(root.context).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, root.context.dp(6), 0, 0)
                    isVisible = false
                }

                replyBox = LinearLayout(root.context).apply {
                    orientation = VERTICAL
                    isVisible = false
                    setPadding(0, root.context.dp(6), 0, 0)
                }
                val replyRow = LinearLayout(root.context).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                replyInput = EditText(root.context).apply {
                    background = null
                    typeface = fonts.regular
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    isSingleLine = true
                    imeOptions = EditorInfo.IME_ACTION_SEND
                    layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                }
                replySendBtn = ImageButton(root.context).apply {
                    setImageResource(R.drawable.ic_send)
                    applyBorderlessRipple()
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    layoutParams = LayoutParams(root.context.dp(36), root.context.dp(36))
                }
                replyRow.addView(replyInput)
                replyRow.addView(replySendBtn)
                replyUnderline = View(root.context).apply {
                    layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, root.context.dp(1))
                }
                replyBox.addView(replyRow)
                replyBox.addView(replyUnderline)

                contentArea.addView(metaRow)
                contentArea.addView(titleTv)
                contentArea.addView(bodyTv)
                contentArea.addView(actionsRow)
                contentArea.addView(replyBox)

                divider = View(root.context).apply {
                    layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, root.context.dp(1))
                }

                root.addView(contentArea)
                root.addView(divider)
            }

            fun bind(item: LauncherNotification, showDivider: Boolean) {
                val relTime = DateUtils.getRelativeTimeSpanString(
                    item.timestamp,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS
                ).toString()

                metaTv.text = buildString {
                    append(item.appName)
                    append(" · ")
                    append(relTime)
                    if (item.isOngoing) append(" · Ongoing")
                }
                metaTv.setTextColor(palette.onSurfaceSecondary)
                muteBtn.setColorFilter(palette.onSurfaceSecondary.withAlpha(0.85f))

                titleTv.text = item.title
                titleTv.setTextColor(palette.onSurfacePrimary)
                titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f * fontScale)

                bodyTv.isVisible = item.text.isNotBlank()
                bodyTv.text = item.text
                bodyTv.setTextColor(palette.onSurfacePrimary.withAlpha(0.86f))
                bodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * fontScale)

                divider.isVisible = showDivider
                divider.setBackgroundColor(palette.hairlineColor)

                contentArea.setOnClickListener { onOpenNotification(item) }
                contentArea.setOnLongClickListener {
                    onRequestFilterRule(item)
                    true
                }
                muteBtn.setOnClickListener { onRequestFilterRule(item) }

                // Zero-alloc pooled action buttons (reused across binds, 0 Views created during scroll)
                replyBox.isVisible = false
                val hasReply = item.replyAction != null
                val hasRegular = item.actions.isNotEmpty()
                actionsRow.isVisible = hasReply || hasRegular

                // Ensure slot 0 (replyBtn) + up to 4 regular action slots exist once
                if (actionsRow.childCount == 0) {
                    val replyBtn = TextView(context).apply {
                        typeface = fonts.semiBold
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        setPadding(0, context.dp(2), context.dp(16), context.dp(2))
                        isVisible = false
                    }
                    actionsRow.addView(replyBtn)
                    repeat(4) {
                        val actBtn = TextView(context).apply {
                            typeface = fonts.medium
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                            setPadding(0, context.dp(2), context.dp(16), context.dp(2))
                            applySelectableRipple()
                            isVisible = false
                        }
                        actionsRow.addView(actBtn)
                    }
                }

                val replyBtn = actionsRow.getChildAt(0) as TextView
                replyBtn.isVisible = hasReply
                if (hasReply) {
                    replyBtn.text = item.replyAction?.actionTitle ?: "Balas"
                    replyBtn.setTextColor(palette.accentColor)
                    replyBtn.setOnClickListener {
                        replyBox.isVisible = !replyBox.isVisible
                        if (!replyBox.isVisible) replyInput.hideKeyboard()
                    }

                    replyInput.hint = item.replyAction?.remoteInputLabel ?: "Tulis balasan..."
                    replyInput.setTextColor(palette.onSurfacePrimary)
                    replyInput.setHintTextColor(palette.onSurfaceSecondary.withAlpha(0.7f))
                    replySendBtn.setColorFilter(palette.accentColor)
                    replyUnderline.setBackgroundColor(palette.hairlineColor)

                    val doSend = {
                        val txt = replyInput.text.toString().trim()
                        if (txt.isNotEmpty()) {
                            onSendInlineReply(item, txt)
                            replyInput.setText("")
                            replyBox.isVisible = false
                            replyInput.hideKeyboard()
                        }
                    }
                    replySendBtn.setOnClickListener { doSend() }
                    replyInput.setOnEditorActionListener { _, actionId, _ ->
                        if (actionId == EditorInfo.IME_ACTION_SEND) {
                            doSend()
                            true
                        } else false
                    }
                }

                for (slot in 0 until 4) {
                    val actionTv = actionsRow.getChildAt(slot + 1) as TextView
                    if (slot < item.actions.size) {
                        val action = item.actions[slot]
                        actionTv.isVisible = true
                        actionTv.text = action.title
                        actionTv.setTextColor(palette.onSurfaceSecondary)
                        actionTv.setOnClickListener { onTriggerNotificationAction(action) }
                    } else {
                        actionTv.isVisible = false
                    }
                }
            }
        }
    }

    private object NotifDiff : DiffUtil.ItemCallback<LauncherNotification>() {
        override fun areItemsTheSame(a: LauncherNotification, b: LauncherNotification) = a.key == b.key
        override fun areContentsTheSame(a: LauncherNotification, b: LauncherNotification) = a == b
    }
}
