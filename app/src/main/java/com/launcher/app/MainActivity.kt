package com.launcher.app

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import android.view.Choreographer
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.launcher.app.data.prefs.BentoTileIds
import com.launcher.app.data.prefs.LauncherUserPreferences
import com.launcher.app.data.repository.VipAppDisplay
import com.launcher.app.domain.MathResult
import com.launcher.app.domain.NotificationFilterRule
import com.launcher.app.domain.TerminalCommand
import com.launcher.app.domain.TerminalResult
import com.launcher.app.system.AdaptivePalette
import com.launcher.app.system.InstalledApp
import com.launcher.app.system.NotificationBridge
import com.launcher.app.system.openHomeSettings
import com.launcher.app.system.openNotificationAccessSettings
import com.launcher.app.ui.CustomSheetHost
import com.launcher.app.ui.LauncherFonts
import com.launcher.app.ui.SheetActionItem
import com.launcher.app.ui.ThreePaneContainer
import com.launcher.app.ui.dp
import com.launcher.app.ui.drawer.AllAppsOverlayView
import com.launcher.app.ui.home.HomePaneView
import com.launcher.app.ui.notifications.FilterRuleDialogs
import com.launcher.app.ui.notifications.NotificationHubPaneView
import com.launcher.app.ui.settings.SettingsOverlayView
import com.launcher.app.ui.terminal.CustomCommandDialog
import com.launcher.app.ui.terminal.TerminalPaneView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var container: AppContainer
    private lateinit var fonts: LauncherFonts
    private lateinit var rootHost: FrameLayout
    private lateinit var threePaneContainer: ThreePaneContainer
    private var settingsOverlay: SettingsOverlayView? = null
    private lateinit var sheetHost: CustomSheetHost

    private lateinit var notifPane: NotificationHubPaneView
    private lateinit var homePane: HomePaneView
    private lateinit var terminalPane: TerminalPaneView
    private lateinit var allAppsOverlay: AllAppsOverlayView

    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AppWidgetHost
    private var pendingWidgetId: Int = -1
    private var boundWidgetId: Int = -1

    private var latestPrefs = LauncherUserPreferences()
    private var latestPalette = AdaptivePalette.DefaultDark
    private var latestCommands: List<TerminalCommand> = emptyList()
    private var latestRules: List<NotificationFilterRule> = emptyList()
    private var latestHiddenApps: List<InstalledApp> = emptyList()
    private var latestVipCount = 0
    private var isNotifConnected = false
    private var lastSysTop = -1
    private var lastSysBottom = -1

    private val pickWidgetLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val widgetId = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) ?: pendingWidgetId
        if (result.resultCode == Activity.RESULT_OK && widgetId != -1) {
            val info = appWidgetManager.getAppWidgetInfo(widgetId)
            if (info?.configure != null) {
                val configIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                    component = info.configure
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                }
                try {
                    configureWidgetLauncher.launch(configIntent)
                    return@registerForActivityResult
                } catch (_: Exception) {
                    // Proceed directly if configure activity cannot be launched
                }
            }
            commitAndroidWidget(widgetId)
        } else if (pendingWidgetId != -1) {
            appWidgetHost.deleteAppWidgetId(pendingWidgetId)
            pendingWidgetId = -1
        }
    }

    private val configureWidgetLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val widgetId = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) ?: pendingWidgetId
        if (result.resultCode == Activity.RESULT_OK && widgetId != -1) {
            commitAndroidWidget(widgetId)
        } else if (pendingWidgetId != -1) {
            appWidgetHost.deleteAppWidgetId(pendingWidgetId)
            pendingWidgetId = -1
        }
    }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val res = runCatching {
                val json = container.exportBackupJson()
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        ?: error("Gagal membuka file tujuan")
                }
            }
            showToast(if (res.isSuccess) "Backup JSON berhasil disimpan" else "Gagal ekspor: ${res.exceptionOrNull()?.message}")
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val readRes = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Gagal membaca file backup")
                }
            }
            val json = readRes.getOrNull()
            if (json == null) {
                showToast("Gagal membaca file: ${readRes.exceptionOrNull()?.message}")
            } else {
                val importRes = container.importBackupJson(json)
                showToast(
                    if (importRes.isSuccess) "Backup JSON berhasil dipulihkan"
                    else "Backup tidak valid: ${importRes.exceptionOrNull()?.message}"
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setBackgroundDrawable(null)
        requestHighestRefreshRate()

        container = (application as LauncherApp).container
        fonts = LauncherFonts(this)
        appWidgetManager = AppWidgetManager.getInstance(applicationContext)
        appWidgetHost = AppWidgetHost(applicationContext, APPWIDGET_HOST_ID)

        sheetHost = CustomSheetHost(this, fonts)

        notifPane = NotificationHubPaneView(
            context = this,
            fonts = fonts,
            onOpenNotificationAccess = { openNotificationAccessSettings(this) },
            onOpenNotification = { NotificationBridge.openNotification(it) },
            onTriggerNotificationAction = { action ->
                val ok = NotificationBridge.triggerAction(action)
                if (!ok) showToast("Aksi notifikasi tidak tersedia")
            },
            onDismissNotification = { NotificationBridge.dismissNotification(it) },
            onSendInlineReply = { notif, text ->
                val sent = NotificationBridge.sendInlineReply(this, notif, text)
                showToast(if (sent) "Balasan terkirim ke ${notif.appName}" else "Gagal mengirim balasan cepat")
            },
            onRequestFilterRule = { notif ->
                FilterRuleDialogs.showCreateFromNotification(this, sheetHost, fonts, latestPalette, notif) { pkg, kw, autoDismiss ->
                    lifecycleScope.launch {
                        container.notificationRepository.addRule(pkg, kw, autoDismiss)
                        showToast("Aturan filter notifikasi ditambahkan")
                    }
                }
            },
            onOpenManageRules = { openManageRulesSheet() },
            onOpenSettings = { openSettingsOverlay() }
        )

        homePane = HomePaneView(
            context = this,
            fonts = fonts,
            iconCache = container.iconCache,
            uiScope = lifecycleScope,
            onClockClick = { container.appMonitor.openClock() },
            onDateClick = { container.appMonitor.openCalendar() },
            onLaunchApp = { pkg, act ->
                container.appMonitor.launchApp(pkg, act)
                lifecycleScope.launch { container.appRepository.recordAppLaunch(pkg) }
            },
            onOpenNotification = { NotificationBridge.openNotification(it) },
            onVipLongPress = { vip, index, total -> openVipActionSheet(vip, index, total) },
            onOpenAllApps = { threePaneContainer.openAllAppsImmediate() },
            onMediaTogglePlayPause = { NotificationBridge.togglePlayPause() },
            onMediaSkipNext = { NotificationBridge.skipNext() },
            onMediaOpenApp = { NotificationBridge.openMediaApp(this) }
        )

        terminalPane = TerminalPaneView(
            context = this,
            fonts = fonts,
            iconCache = container.iconCache,
            uiScope = lifecycleScope,
            onExecuteResult = { result, rawQuery -> handleTerminalResult(result, rawQuery) },
            onEditQuickNoteRequest = { openQuickNoteSheet() },
            onCopyCalcText = { formatted ->
                copyToClipboard(formatted)
                showToast("Hasil $formatted disalin ke clipboard")
            },
            onPickAndroidWidget = { launchAndroidWidgetPicker() },
            onOpenCommandManager = { openCommandManagerSheet() },
            onOpenSettings = { openSettingsOverlay() }
        )

        allAppsOverlay = AllAppsOverlayView(
            context = this,
            fonts = fonts,
            iconCache = container.iconCache,
            uiScope = lifecycleScope,
            onLaunchApp = { app ->
                threePaneContainer.snapAllAppsClosed()
                container.appMonitor.launchApp(app.packageName, app.activityName)
                lifecycleScope.launch { container.appRepository.recordAppLaunch(app.packageName) }
            },
            onAppLongPress = { app, isVip -> openDrawerAppActionSheet(app, isVip) },
            onDismiss = { threePaneContainer.snapAllAppsClosed() }
        )

        threePaneContainer = ThreePaneContainer(
            context = this,
            pane0 = notifPane,
            pane1 = homePane,
            pane2 = terminalPane,
            allAppsView = allAppsOverlay,
            canAllAppsSwipeDown = { allAppsOverlay.canSwipeDownToClose() },
            onPageLeaving = { page ->
                if (page == 2) terminalPane.onPaneBecameInactive()
            },
            onPageSettled = { page ->
                if (page == 2) {
                    terminalPane.onPaneBecameActive(latestPrefs.autoFocusTerminalKeyboard)
                } else {
                    terminalPane.onPaneBecameInactive()
                }
            },
            onAllAppsOpened = { allAppsOverlay.resetOnOpen() },
            onAllAppsClosed = {}
        ).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        rootHost = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            addView(threePaneContainer)
            addView(sheetHost)
        }
        setContentView(rootHost)

        ViewCompat.setOnApplyWindowInsetsListener(rootHost) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())

            if (sysBars.top != lastSysTop || sysBars.bottom != lastSysBottom) {
                lastSysTop = sysBars.top
                lastSysBottom = sysBars.bottom
                notifPane.applySystemInsets(sysBars.top, sysBars.bottom)
                homePane.applySystemInsets(sysBars.top, sysBars.bottom)
                terminalPane.applySystemInsets(sysBars.top, sysBars.bottom)
                allAppsOverlay.applySystemInsets(sysBars.top, sysBars.bottom)
                settingsOverlay?.applySystemInsets(sysBars.top, sysBars.bottom)
                threePaneContainer.applyBottomInset(sysBars.bottom)
            }
            sheetHost.applyBottomInset(maxOf(sysBars.bottom, ime.bottom))
            terminalPane.applyImeTranslation(ime.bottom)
            insets
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    sheetHost.isSheetOpen -> sheetHost.dismiss()
                    settingsOverlay?.isVisible == true -> settingsOverlay?.closeAnimated()
                    threePaneContainer.isAllAppsOpen -> threePaneContainer.snapAllAppsClosed()
                    threePaneContainer.currentPage != 1 -> threePaneContainer.smoothScrollToPage(1)
                }
            }
        })

        observeCriticalHomeState()
        Choreographer.getInstance().postFrameCallback {
            observeSecondaryPanesState()
        }
    }

    override fun onStart() {
        super.onStart()
        try {
            appWidgetHost.startListening()
        } catch (_: Exception) {}
    }

    override fun onStop() {
        try {
            appWidgetHost.stopListening()
        } catch (_: Exception) {}
        super.onStop()
    }

    private fun launchAndroidWidgetPicker() {
        try {
            pendingWidgetId = appWidgetHost.allocateAppWidgetId()
            val pickIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
            }
            pickWidgetLauncher.launch(pickIntent)
        } catch (_: Exception) {
            showToast("Pemilih widget Android tidak tersedia di perangkat ini")
        }
    }

    private fun commitAndroidWidget(widgetId: Int) {
        if (boundWidgetId != -1 && boundWidgetId != widgetId) {
            appWidgetHost.deleteAppWidgetId(boundWidgetId)
        }
        pendingWidgetId = -1
        lifecycleScope.launch {
            container.preferences.setAppWidgetId(widgetId)
        }
        bindHostedWidgetView(widgetId)
        showToast("Widget Android terpasang di Pane 2")
    }

    private fun removeAndroidWidget() {
        if (boundWidgetId != -1) {
            appWidgetHost.deleteAppWidgetId(boundWidgetId)
            boundWidgetId = -1
        }
        terminalPane.setHostedAndroidWidget(null)
        lifecycleScope.launch {
            container.preferences.setAppWidgetId(-1)
        }
        showToast("Widget Android dihapus")
    }

    private fun bindHostedWidgetView(widgetId: Int) {
        if (widgetId == -1) {
            boundWidgetId = -1
            terminalPane.setHostedAndroidWidget(null)
            return
        }
        if (boundWidgetId == widgetId) return
        val info = appWidgetManager.getAppWidgetInfo(widgetId) ?: return
        try {
            val hostView = appWidgetHost.createView(applicationContext, widgetId, info)
            hostView.setAppWidget(widgetId, info)
            boundWidgetId = widgetId
            terminalPane.setHostedAndroidWidget(hostView)
        } catch (_: Exception) {}
    }

    private fun openVipActionSheet(vip: VipAppDisplay, index: Int, total: Int) {
        lifecycleScope.launch {
            val shortcuts = container.appMonitor.loadAppShortcuts(vip.packageName)
            val actions = buildList {
                shortcuts.forEach { sc ->
                    add(SheetActionItem(label = sc.label, subtitle = "Pintasan aplikasi", isAccent = true) {
                        container.appMonitor.launchShortcut(sc.packageName, sc.id)
                    })
                }
                if (index > 0) {
                    add(SheetActionItem("Pindah ke Atas") {
                        lifecycleScope.launch { container.appRepository.moveVip(vip.packageName, true) }
                    })
                }
                if (index < total - 1) {
                    add(SheetActionItem("Pindah ke Bawah") {
                        lifecycleScope.launch { container.appRepository.moveVip(vip.packageName, false) }
                    })
                }
                add(SheetActionItem("Ubah Nama Aplikasi") {
                    openRenameAppSheet(vip.packageName, vip.label)
                })
                add(SheetActionItem("Hapus dari VIP") {
                    lifecycleScope.launch { container.appRepository.unpinFromVip(vip.packageName) }
                })
                add(SheetActionItem("Info Aplikasi") {
                    container.appMonitor.openAppInfo(vip.packageName)
                })
            }
            sheetHost.showActionSheet(title = vip.label, subtitle = vip.packageName, items = actions)
        }
    }

    private fun openDrawerAppActionSheet(app: InstalledApp, isVip: Boolean) {
        lifecycleScope.launch {
            val shortcuts = container.appMonitor.loadAppShortcuts(app.packageName)
            val actions = buildList {
                shortcuts.forEach { sc ->
                    add(SheetActionItem(label = sc.label, subtitle = "Pintasan aplikasi", isAccent = true) {
                        threePaneContainer.snapAllAppsClosed()
                        container.appMonitor.launchShortcut(sc.packageName, sc.id)
                    })
                }
                add(SheetActionItem(if (isVip) "Hapus dari VIP" else "Sematkan ke VIP") {
                    lifecycleScope.launch {
                        if (!isVip) {
                            val res = container.appRepository.pinToVip(app)
                            showToast(
                                if (res.isSuccess) "${app.label} ditambahkan ke VIP"
                                else res.exceptionOrNull()?.message ?: "Maksimal 8 aplikasi VIP"
                            )
                        } else {
                            container.appRepository.unpinFromVip(app.packageName)
                            showToast("${app.label} dihapus dari VIP")
                        }
                    }
                })
                add(SheetActionItem("Ubah Nama Aplikasi") {
                    openRenameAppSheet(app.packageName, app.label)
                })
                add(SheetActionItem("Sembunyikan Aplikasi") {
                    lifecycleScope.launch {
                        container.preferences.hidePackage(app.packageName)
                        showToast("${app.label} disembunyikan")
                    }
                })
                add(SheetActionItem("Info Aplikasi") {
                    container.appMonitor.openAppInfo(app.packageName)
                })
                add(SheetActionItem("Uninstall") {
                    container.appMonitor.requestUninstall(app.packageName)
                })
            }
            sheetHost.showActionSheet(title = app.label, subtitle = app.packageName, items = actions)
        }
    }

    private fun openRenameAppSheet(packageName: String, currentLabel: String) {
        sheetHost.showTextInputSheet(
            title = "Ubah Nama Aplikasi",
            subtitle = packageName,
            initialText = currentLabel,
            hint = "Nama baru...",
            positiveLabel = "Simpan",
            neutralLabel = "Reset Asli",
            onSubmit = { newName ->
                lifecycleScope.launch {
                    container.appRepository.renameApp(packageName, newName)
                    showToast("Nama aplikasi diperbarui")
                }
            },
            onNeutral = {
                lifecycleScope.launch {
                    container.appRepository.resetAppName(packageName)
                    showToast("Nama aplikasi dikembalikan ke bawaan")
                }
            }
        )
    }

    private fun openQuickNoteSheet() {
        sheetHost.showTextInputSheet(
            title = "Catatan Kilat",
            initialText = latestPrefs.quickNote,
            hint = "Tulis catatan cepat (resi, to-do, ide)...",
            positiveLabel = "Simpan",
            neutralLabel = "Hapus",
            multiLine = true,
            onSubmit = { note ->
                lifecycleScope.launch { container.preferences.setQuickNote(note) }
            },
            onNeutral = {
                lifecycleScope.launch { container.preferences.setQuickNote("") }
            }
        )
    }

    private fun openBentoEditorSheet() {
        val workingOrder = latestPrefs.bentoOrder.toMutableList()
        val workingDisabled = latestPrefs.disabledBentoTiles.toMutableSet()

        fun renderEditor() {
            sheetHost.showCustomSheet(
                title = "Editor Bento Grid",
                subtitle = "Atur urutan dan aktifkan/matikan tile Pane 2"
            ) { container ->
                workingOrder.forEachIndexed { idx, tileId ->
                    val enabled = !workingDisabled.contains(tileId)
                    val row = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(10), 0, dp(10))
                    }
                    row.addView(TextView(this@MainActivity).apply {
                        text = BentoTileIds.labelFor(tileId)
                        typeface = fonts.semiBold
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                        setTextColor(latestPalette.onSurfacePrimary)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    if (idx > 0) {
                        row.addView(sheetHost.makeFlatButton("↑", isPrimary = false) {
                            val item = workingOrder.removeAt(idx)
                            workingOrder.add(idx - 1, item)
                            lifecycleScope.launch { this@MainActivity.container.preferences.setBentoConfig(workingOrder, workingDisabled) }
                            renderEditor()
                        }.apply {
                            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6)
                        })
                    }
                    row.addView(sheetHost.makeFlatButton(if (enabled) "AKTIF" else "MATI", isPrimary = enabled) {
                        if (enabled) workingDisabled.add(tileId) else workingDisabled.remove(tileId)
                        lifecycleScope.launch { this@MainActivity.container.preferences.setBentoConfig(workingOrder, workingDisabled) }
                        renderEditor()
                    })
                    container.addView(row)
                    if (idx < workingOrder.lastIndex) container.addView(sheetHost.makeHairline())
                }
            }
        }
        renderEditor()
    }

    private fun requestHighestRefreshRate() {
        try {
            val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return

            val currentMode = activeDisplay.mode
            val bestMode = activeDisplay.supportedModes
                .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                .maxByOrNull { it.refreshRate } ?: return

            val params = window.attributes
            params.preferredDisplayModeId = bestMode.modeId
            window.attributes = params
        } catch (_: Exception) {}
    }

    private fun observeCriticalHomeState() {
        lifecycleScope.launch {
            combine(
                container.wallpaperEngine.palette,
                container.preferences.preferencesFlow
            ) { palette, prefs -> palette to prefs }.collect { (palette, prefs) ->
                latestPalette = palette
                latestPrefs = prefs
                val scale = prefs.fontScalePreset.scale
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !palette.isDarkWallpaper
                controller.isAppearanceLightNavigationBars = !palette.isDarkWallpaper

                notifPane.applyTheme(palette, scale, prefs.bentoThemeStyle)
                homePane.applyTheme(palette, scale, prefs.homeClockAlignment)
                terminalPane.applyTheme(palette, scale, prefs.bentoThemeStyle)
                terminalPane.updateBentoUserContent(prefs.quickNote, prefs.lastCalcResult)
                terminalPane.updateBentoLayoutConfig(prefs.bentoOrder, prefs.disabledBentoTiles)
                allAppsOverlay.applyTheme(palette, scale)
                settingsOverlay?.applyTheme(palette)
                sheetHost.applyTheme(palette)
                threePaneContainer.applyIndicatorPalette(palette)
                bindHostedWidgetView(prefs.appWidgetId)
            }
        }

        lifecycleScope.launch {
            combine(
                container.appRepository.vipApps,
                container.notificationRepository.partitionedNotifications,
                container.preferences.preferencesFlow
            ) { vips, notifs, prefs -> Triple(vips, notifs, prefs.showAppIconsOnHome) }
                .collect { (vips, notifs, showIcons) ->
                    latestVipCount = vips.size
                    val inboxByPkg = notifs.inbox.groupBy { it.packageName }
                    homePane.updateVipAndNotifications(vips, inboxByPkg, showIcons)
                    container.iconCache.preloadBatch(vips.map { it.packageName to it.activityName })
                }
        }

        lifecycleScope.launch {
            container.notificationRepository.activeMedia.collect { media ->
                homePane.updateMedia(media)
            }
        }

    }

    private fun observeSecondaryPanesState() {
        lifecycleScope.launch {
            combine(
                container.notificationRepository.isConnected,
                container.notificationRepository.partitionedNotifications
            ) { connected, partitioned -> connected to partitioned }
                .collect { (connected, partitioned) ->
                    isNotifConnected = connected
                    notifPane.updateState(connected, partitioned.inbox, partitioned.muted)
                }
        }

        lifecycleScope.launch {
            container.notificationRepository.filterRules.collect { rules ->
                latestRules = rules
            }
        }

        lifecycleScope.launch {
            combine(
                container.appRepository.installedApps,
                container.appRepository.vipApps,
                container.preferences.preferencesFlow
            ) { installed, vips, prefs -> Triple(installed, vips.map { it.packageName }.toSet(), prefs.hiddenPackages) }
                .collect { (installed, vipSet, hiddenSet) ->
                    latestHiddenApps = installed.filter { hiddenSet.contains(it.packageName) }
                    val visible = installed.filterNot { hiddenSet.contains(it.packageName) }
                    allAppsOverlay.updateData(visible, vipSet)
                }
        }

        lifecycleScope.launch {
            combine(
                container.appRepository.terminalApps,
                container.commandRepository.commands
            ) { apps, cmds -> apps to cmds }
                .collect { (apps, cmds) ->
                    latestCommands = cmds
                    terminalPane.updateData(apps, cmds)
                }
        }
    }

    private fun handleTerminalResult(result: TerminalResult, rawQuery: String) {
        if (rawQuery.isNotEmpty()) {
            lifecycleScope.launch { container.preferences.pushTerminalHistory(rawQuery) }
        }
        when (result) {
            is TerminalResult.UnitConversionResult -> {
                copyToClipboard(result.copyValue)
                lifecycleScope.launch { container.preferences.setLastCalcResult(result.formattedResult) }
                showToast("Hasil ${result.formattedResult} disalin ke clipboard")
            }
            is TerminalResult.CalculatorResult -> {
                val math = result.mathResult
                if (math is MathResult.Success) {
                    copyToClipboard(math.formatted)
                    lifecycleScope.launch { container.preferences.setLastCalcResult(math.formatted) }
                    showToast("Hasil ${math.formatted} disalin ke clipboard")
                }
            }
            is TerminalResult.WebCommandAction -> container.appMonitor.openUrl(result.encodedUrl)
            is TerminalResult.SystemSettingAction -> container.appMonitor.openSystemSetting(result.setting.id)
            is TerminalResult.AppLaunchAction -> {
                container.appMonitor.launchApp(result.app.packageName, result.app.activityName)
                lifecycleScope.launch { container.appRepository.recordAppLaunch(result.app.packageName) }
            }
            is TerminalResult.AppInfoAction -> container.appMonitor.openAppInfo(result.app.packageName)
        }
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Tool Launcher Result", text))
    }

    private fun openManageRulesSheet() {
        FilterRuleDialogs.showManageRules(
            context = this,
            sheetHost = sheetHost,
            fonts = fonts,
            palette = latestPalette,
            rules = latestRules,
            onAddRule = { pkg, kw, autoDismiss ->
                lifecycleScope.launch { container.notificationRepository.addRule(pkg, kw, autoDismiss) }
            },
            onToggleRule = { rule ->
                lifecycleScope.launch { container.notificationRepository.toggleRule(rule) }
            },
            onDeleteRule = { rule ->
                lifecycleScope.launch { container.notificationRepository.deleteRule(rule) }
            }
        )
    }

    private fun openCommandManagerSheet() {
        CustomCommandDialog.show(
            context = this,
            sheetHost = sheetHost,
            fonts = fonts,
            palette = latestPalette,
            commands = latestCommands,
            onSave = { prefix, label, template, pinned ->
                lifecycleScope.launch {
                    val res = container.commandRepository.saveCommand(0L, prefix, label, template, pinned)
                    if (res.isFailure) showToast(res.exceptionOrNull()?.message ?: "Gagal menyimpan command")
                }
            },
            onTogglePinned = { cmd ->
                lifecycleScope.launch { container.commandRepository.togglePinned(cmd) }
            },
            onDelete = { cmd ->
                lifecycleScope.launch { container.commandRepository.deleteCommand(cmd) }
            }
        )
    }

    private fun getOrCreateSettingsOverlay(): SettingsOverlayView {
        settingsOverlay?.let { return it }
        val overlay = SettingsOverlayView(
            context = this,
            fonts = fonts,
            sheetHost = sheetHost,
            onSetShowIcons = { show -> lifecycleScope.launch { container.preferences.setShowAppIconsOnHome(show) } },
            onSetFontScale = { preset -> lifecycleScope.launch { container.preferences.setFontScalePreset(preset) } },
            onSetBentoTheme = { style -> lifecycleScope.launch { container.preferences.setBentoThemeStyle(style) } },
            onSetClockAlignment = { align -> lifecycleScope.launch { container.preferences.setHomeClockAlignment(align) } },
            onSetAutoFocusKeyboard = { enabled -> lifecycleScope.launch { container.preferences.setAutoFocusTerminalKeyboard(enabled) } },
            onOpenAllApps = { threePaneContainer.openAllAppsImmediate() },
            onOpenBentoEditor = { openBentoEditorSheet() },
            onPickAndroidWidget = { launchAndroidWidgetPicker() },
            onRemoveAndroidWidget = { removeAndroidWidget() },
            onUnhideApp = { pkg ->
                lifecycleScope.launch {
                    container.preferences.unhidePackage(pkg)
                    showToast("Aplikasi ditampilkan kembali di All Apps")
                }
            },
            onOpenCommands = { openCommandManagerSheet() },
            onOpenNotificationAccess = { openNotificationAccessSettings(this) },
            onOpenFilterRules = { openManageRulesSheet() },
            onExportBackup = { exportBackupLauncher.launch("tool-launcher-backup.json") },
            onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "text/plain")) },
            onOpenHomeSettings = { openHomeSettings(this) },
            onDismiss = {}
        ).apply {
            visibility = View.GONE
        }
        if (lastSysTop >= 0 && lastSysBottom >= 0) {
            overlay.applySystemInsets(lastSysTop, lastSysBottom)
        }
        overlay.applyTheme(latestPalette)
        val sheetIdx = rootHost.indexOfChild(sheetHost)
        if (sheetIdx >= 0) {
            rootHost.addView(overlay, sheetIdx)
        } else {
            rootHost.addView(overlay)
        }
        settingsOverlay = overlay
        return overlay
    }

    private fun openSettingsOverlay() {
        terminalPane.onPaneBecameInactive()
        getOrCreateSettingsOverlay().openAnimated(
            preferences = latestPrefs,
            connected = isNotifConnected,
            vips = latestVipCount,
            hidden = latestHiddenApps
        )
    }

    private fun showToast(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (sheetHost.isSheetOpen) sheetHost.dismiss()
        if (settingsOverlay?.isVisible == true) settingsOverlay?.closeAnimated()
        if (threePaneContainer.isAllAppsOpen) threePaneContainer.snapAllAppsClosed()
        if (threePaneContainer.currentPage != 1) threePaneContainer.smoothScrollToPage(1)
    }

    override fun onResume() {
        super.onResume()
        homePane.refreshDate()
        container.wallpaperEngine.refresh()
        if (threePaneContainer.currentPage == 2) {
            terminalPane.refreshBentoStats()
        }
    }

    companion object {
        private const val APPWIDGET_HOST_ID = 1024
    }
}
