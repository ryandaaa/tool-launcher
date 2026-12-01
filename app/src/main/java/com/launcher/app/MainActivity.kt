package com.launcher.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import com.launcher.app.data.prefs.LauncherUserPreferences
import com.launcher.app.domain.MathResult
import com.launcher.app.domain.NotificationFilterRule
import com.launcher.app.domain.TerminalCommand
import com.launcher.app.domain.TerminalResult
import com.launcher.app.system.AdaptivePalette
import com.launcher.app.system.InstalledApp
import com.launcher.app.system.NotificationBridge
import com.launcher.app.system.openHomeSettings
import com.launcher.app.system.openNotificationAccessSettings
import com.launcher.app.ui.LauncherFonts
import com.launcher.app.ui.ThreePaneContainer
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

class MainActivity : AppCompatActivity() {

    private lateinit var container: AppContainer
    private lateinit var fonts: LauncherFonts
    private lateinit var rootHost: FrameLayout
    private lateinit var threePaneContainer: ThreePaneContainer
    private lateinit var settingsOverlay: SettingsOverlayView

    private lateinit var notifPane: NotificationHubPaneView
    private lateinit var homePane: HomePaneView
    private lateinit var terminalPane: TerminalPaneView
    private lateinit var allAppsOverlay: AllAppsOverlayView

    private var latestPrefs = LauncherUserPreferences()
    private var latestPalette = AdaptivePalette.DefaultDark
    private var latestCommands: List<TerminalCommand> = emptyList()
    private var latestRules: List<NotificationFilterRule> = emptyList()
    private var latestHiddenApps: List<InstalledApp> = emptyList()
    private var latestVipCount = 0
    private var isNotifConnected = false
    private var lastSysTop = -1
    private var lastSysBottom = -1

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
        requestHighestRefreshRate()

        container = (application as LauncherApp).container
        fonts = LauncherFonts(this)

        notifPane = NotificationHubPaneView(
            context = this,
            fonts = fonts,
            onOpenNotificationAccess = { openNotificationAccessSettings(this) },
            onOpenNotification = { NotificationBridge.openNotification(it) },
            onDismissNotification = { NotificationBridge.dismissNotification(it) },
            onSendInlineReply = { notif, text ->
                val sent = NotificationBridge.sendInlineReply(this, notif, text)
                showToast(if (sent) "Balasan terkirim ke ${notif.appName}" else "Gagal mengirim balasan cepat")
            },
            onRequestFilterRule = { notif ->
                FilterRuleDialogs.showCreateFromNotification(this, notif) { pkg, kw, autoDismiss ->
                    lifecycleScope.launch {
                        container.notificationRepository.addRule(pkg, kw, autoDismiss)
                        showToast("Aturan filter notifikasi ditambahkan")
                    }
                }
            },
            onOpenManageRules = { openManageRulesDialog() },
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
            onMoveVip = { pkg, up -> lifecycleScope.launch { container.appRepository.moveVip(pkg, up) } },
            onRemoveVip = { pkg -> lifecycleScope.launch { container.appRepository.unpinFromVip(pkg) } },
            onOpenAppInfo = { pkg -> container.appMonitor.openAppInfo(pkg) },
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
            onExecuteResult = { result -> handleTerminalResult(result) },
            onSaveQuickNote = { note ->
                lifecycleScope.launch { container.preferences.setQuickNote(note) }
            },
            onCopyCalcText = { formatted ->
                copyToClipboard(formatted)
                showToast("Hasil $formatted disalin ke clipboard")
            },
            onOpenCommandManager = { openCommandManagerDialog() },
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
            onToggleVip = { app, shouldPin ->
                lifecycleScope.launch {
                    if (shouldPin) {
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
            },
            onHideApp = { app ->
                lifecycleScope.launch {
                    container.preferences.hidePackage(app.packageName)
                    showToast("${app.label} disembunyikan (bisa dibuka lagi di Pengaturan)")
                }
            },
            onOpenAppInfo = { pkg -> container.appMonitor.openAppInfo(pkg) },
            onUninstallApp = { pkg -> container.appMonitor.requestUninstall(pkg) },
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
            onAllAppsOpened = {
                allAppsOverlay.resetOnOpen()
            },
            onAllAppsClosed = {}
        ).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // In-window 120Hz solid Settings overlay (zero BottomSheetDialog extra Window!)
        settingsOverlay = SettingsOverlayView(
            context = this,
            fonts = fonts,
            onSetShowIcons = { show -> lifecycleScope.launch { container.preferences.setShowAppIconsOnHome(show) } },
            onSetFontScale = { preset -> lifecycleScope.launch { container.preferences.setFontScalePreset(preset) } },
            onSetAutoFocusKeyboard = { enabled -> lifecycleScope.launch { container.preferences.setAutoFocusTerminalKeyboard(enabled) } },
            onOpenAllApps = { threePaneContainer.openAllAppsImmediate() },
            onUnhideApp = { pkg ->
                lifecycleScope.launch {
                    container.preferences.unhidePackage(pkg)
                    showToast("Aplikasi ditampilkan kembali di All Apps")
                }
            },
            onOpenCommands = { openCommandManagerDialog() },
            onOpenNotificationAccess = { openNotificationAccessSettings(this) },
            onOpenFilterRules = { openManageRulesDialog() },
            onExportBackup = { exportBackupLauncher.launch("tool-launcher-backup.json") },
            onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "text/plain")) },
            onOpenHomeSettings = { openHomeSettings(this) },
            onDismiss = {}
        ).apply {
            visibility = View.GONE
        }

        rootHost = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            addView(threePaneContainer)
            addView(settingsOverlay)
        }
        setContentView(rootHost)

        // Apply system bars ONLY when they actually change; IME uses pure GPU translationY (0 relayout!)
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
                settingsOverlay.applySystemInsets(sysBars.top, sysBars.bottom)
                threePaneContainer.applyBottomInset(sysBars.bottom)
            }
            terminalPane.applyImeTranslation(ime.bottom)
            insets
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    settingsOverlay.isVisible -> settingsOverlay.closeAnimated()
                    threePaneContainer.isAllAppsOpen -> threePaneContainer.snapAllAppsClosed()
                    threePaneContainer.currentPage != 1 -> threePaneContainer.smoothScrollToPage(1)
                }
            }
        })

        observeState()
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
        } catch (_: Exception) {
            // Safe fallback
        }
    }

    private fun observeState() {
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

                notifPane.applyTheme(palette, scale)
                homePane.applyTheme(palette, scale)
                terminalPane.applyTheme(palette, scale)
                terminalPane.updateBentoUserContent(prefs.quickNote, prefs.lastCalcResult)
                allAppsOverlay.applyTheme(palette, scale)
                settingsOverlay.applyTheme(palette)
                threePaneContainer.applyIndicatorPalette(palette)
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
                    withContext(Dispatchers.IO) {
                        vips.forEach { container.iconCache.loadIcon(it.packageName, it.activityName) }
                    }
                }
        }

        lifecycleScope.launch {
            container.notificationRepository.activeMedia.collect { media ->
                homePane.updateMedia(media)
            }
        }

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

    private fun handleTerminalResult(result: TerminalResult) {
        when (result) {
            is TerminalResult.CalculatorResult -> {
                val math = result.mathResult
                if (math is MathResult.Success) {
                    copyToClipboard(math.formatted)
                    lifecycleScope.launch { container.preferences.setLastCalcResult(math.formatted) }
                    showToast("Hasil ${math.formatted} disalin ke clipboard")
                }
            }
            is TerminalResult.WebCommandAction -> container.appMonitor.openUrl(result.encodedUrl)
            is TerminalResult.AppLaunchAction -> {
                container.appMonitor.launchApp(result.app.packageName, result.app.activityName)
                lifecycleScope.launch { container.appRepository.recordAppLaunch(result.app.packageName) }
            }
            is TerminalResult.AppInfoAction -> container.appMonitor.openAppInfo(result.app.packageName)
        }
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Calculator Result", text))
    }

    private fun openManageRulesDialog() {
        FilterRuleDialogs.showManageRules(
            context = this,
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

    private fun openCommandManagerDialog() {
        CustomCommandDialog.show(
            context = this,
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

    private fun openSettingsOverlay() {
        terminalPane.onPaneBecameInactive()
        settingsOverlay.openAnimated(
            preferences = latestPrefs,
            connected = isNotifConnected,
            vips = latestVipCount,
            hidden = latestHiddenApps
        )
    }

    private fun showToast(message: String) {
        Snackbar.make(rootHost, message, Snackbar.LENGTH_SHORT).show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (settingsOverlay.isVisible) settingsOverlay.closeAnimated()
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
}
