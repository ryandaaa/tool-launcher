package com.launcher.app.ui.notifications

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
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
import com.launcher.app.system.AdaptivePalette
import com.launcher.app.system.LauncherNotification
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
    private val onDismissNotification: (String) -> Unit,
    private val onSendInlineReply: (LauncherNotification, String) -> Unit,
    private val onRequestFilterRule: (LauncherNotification) -> Unit,
    private val onOpenManageRules: () -> Unit,
    private val onOpenSettings: () -> Unit
) : LinearLayout(context) {

    private var selectedTab = 0 // 0 = Inbox, 1 = Muted, 2 = Action Center
    private var isConnected = false
    private var inboxList: List<LauncherNotification> = emptyList()
    private var mutedList: List<LauncherNotification> = emptyList()
    private var palette: AdaptivePalette = AdaptivePalette.DefaultDark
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
    private var torchStatusTv: TextView? = null

    init {
        orientation = VERTICAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        setPadding(context.dp(24), context.dp(18), context.dp(24), context.dp(14))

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

        // Permission Needed block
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

        // Tab 3: Boxless Action Center (Quick Settings)
        actionCenterContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(0, context.dp(8), 0, context.dp(16))
        }
        actionCenterScroll = ScrollView(context).apply {
            isVisible = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            addView(actionCenterContainer)
        }
        addView(actionCenterScroll)

        applyTheme(palette, fontScale)
    }

    fun applySystemInsets(top: Int, bottom: Int) {
        setPadding(context.dp(24), top + context.dp(14), context.dp(24), bottom + context.dp(34))
    }

    fun applyTheme(newPalette: AdaptivePalette, newFontScale: Float) {
        palette = newPalette
        fontScale = newFontScale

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
        rebuildActionCenter()
        adapter.notifyDataSetChanged()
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
            rebuildActionCenter()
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

    private fun rebuildActionCenter() {
        actionCenterContainer.removeAllViews()
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val batteryPct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

        val actions = listOf(
            Triple("Senter (Flashlight)", if (torchEnabled) "Aktif — ketuk untuk matikan" else "Mati — ketuk untuk nyalakan") {
                toggleTorch()
            },
            Triple("Internet & Wi-Fi", "Buka panel konektivitas sistem") {
                openIntentSafe(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) {
                    openIntentSafe(Intent(Settings.ACTION_WIFI_SETTINGS))
                }
            },
            Triple("Volume & Suara", "Atur media, dering, dan alarm") {
                openIntentSafe(Intent(Settings.Panel.ACTION_VOLUME)) {
                    openIntentSafe(Intent(Settings.ACTION_SOUND_SETTINGS))
                }
            },
            Triple("Bluetooth", "Perangkat terhubung & pairing") {
                openIntentSafe(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            },
            Triple("Layar & Kecerahan", "Kecerahan, refresh rate, & tema") {
                openIntentSafe(Intent(Settings.ACTION_DISPLAY_SETTINGS))
            },
            Triple(
                "Baterai" + if (batteryPct >= 0) " ($batteryPct%)" else "",
                "Penggunaan daya & hemat baterai"
            ) {
                openIntentSafe(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) {
                    openIntentSafe(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
                }
            },
            Triple("Pengaturan Launcher", "VIP, Custom Command, Backup JSON") {
                onOpenSettings()
            }
        )

        actions.forEachIndexed { idx, (title, subtitle, onClick) ->
            val row = LinearLayout(context).apply {
                orientation = VERTICAL
                setPadding(0, context.dp(12), 0, context.dp(12))
                applySelectableRipple()
                setOnClickListener { onClick() }
            }
            val titleTv = TextView(context).apply {
                text = title
                typeface = fonts.semiBold
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f * fontScale)
                setTextColor(palette.onSurfacePrimary)
            }
            val subTv = TextView(context).apply {
                text = subtitle
                typeface = fonts.regular
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * fontScale)
                setTextColor(if (idx == 0 && torchEnabled) palette.accentColor else palette.onSurfaceSecondary)
                setPadding(0, context.dp(2), 0, 0)
            }
            if (idx == 0) torchStatusTv = subTv
            row.addView(titleTv)
            row.addView(subTv)
            actionCenterContainer.addView(row)

            if (idx < actions.lastIndex) {
                actionCenterContainer.addView(View(context).apply {
                    layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(1))
                    setBackgroundColor(palette.hairlineColor)
                })
            }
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
            torchStatusTv?.text = if (torchEnabled) "Aktif — ketuk untuk matikan" else "Mati — ketuk untuk nyalakan"
            torchStatusTv?.setTextColor(if (torchEnabled) palette.accentColor else palette.onSurfaceSecondary)
        } catch (_: Exception) {
            // Safe fallback
        }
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
            private val replyToggleTv: TextView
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
                // Larger, comfortable 40dp one-handed touch target for mute button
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
                replyToggleTv = TextView(root.context).apply {
                    text = "Balas"
                    typeface = fonts.medium
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setPadding(0, root.context.dp(6), root.context.dp(12), root.context.dp(2))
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
                contentArea.addView(replyToggleTv)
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

                val hasReply = item.replyAction != null
                replyToggleTv.isVisible = hasReply
                replyBox.isVisible = false
                if (hasReply) {
                    replyToggleTv.text = "Balas"
                    replyToggleTv.setTextColor(palette.accentColor)
                    replyInput.hint = item.replyAction?.remoteInputLabel ?: "Tulis balasan..."
                    replyInput.setTextColor(palette.onSurfacePrimary)
                    replyInput.setHintTextColor(palette.onSurfaceSecondary.withAlpha(0.7f))
                    replySendBtn.setColorFilter(palette.accentColor)
                    replyUnderline.setBackgroundColor(palette.hairlineColor)

                    replyToggleTv.setOnClickListener {
                        replyBox.isVisible = !replyBox.isVisible
                        replyToggleTv.text = if (replyBox.isVisible) "Tutup balasan" else "Balas"
                        if (!replyBox.isVisible) replyInput.hideKeyboard()
                    }
                    val doSend = {
                        val txt = replyInput.text.toString().trim()
                        if (txt.isNotEmpty()) {
                            onSendInlineReply(item, txt)
                            replyInput.setText("")
                            replyBox.isVisible = false
                            replyToggleTv.text = "Balas"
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
            }
        }
    }

    private object NotifDiff : DiffUtil.ItemCallback<LauncherNotification>() {
        override fun areItemsTheSame(a: LauncherNotification, b: LauncherNotification) = a.key == b.key
        override fun areContentsTheSame(a: LauncherNotification, b: LauncherNotification) = a == b
    }
}
