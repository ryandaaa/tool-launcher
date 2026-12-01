package com.launcher.app.system

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.launcher.app.domain.FilterableNotification
import com.launcher.app.domain.NotificationFilterEngine
import com.launcher.app.domain.NotificationFilterRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

data class ReplyActionInfo(
    val actionTitle: String,
    val remoteInputKey: String,
    val remoteInputLabel: String,
    val pendingIntent: PendingIntent,
    val remoteInput: RemoteInput
)

data class NotificationActionInfo(
    val title: String,
    val pendingIntent: PendingIntent
)

data class LauncherNotification(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val timestamp: Long,
    val isOngoing: Boolean,
    val contentIntent: PendingIntent?,
    val replyAction: ReplyActionInfo?,
    val actions: List<NotificationActionInfo> = emptyList()
) {
    fun toFilterable(): FilterableNotification = FilterableNotification(
        key = key,
        packageName = packageName,
        appName = appName,
        title = title,
        text = text,
        timestamp = timestamp,
        isOngoing = isOngoing
    )
}

data class ActiveMediaState(
    val title: String,
    val artist: String,
    val packageName: String,
    val isPlaying: Boolean
)

object NotificationBridge {

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _notifications = MutableStateFlow<List<LauncherNotification>>(emptyList())
    val notifications: StateFlow<List<LauncherNotification>> = _notifications.asStateFlow()

    private val _activeNotificationCount = MutableStateFlow(0)
    val activeNotificationCount: StateFlow<Int> = _activeNotificationCount.asStateFlow()

    private val _activeMedia = MutableStateFlow<ActiveMediaState?>(null)
    val activeMedia: StateFlow<ActiveMediaState?> = _activeMedia.asStateFlow()

    @Volatile
    private var serviceRef: WeakReference<LauncherNotificationService>? = null

    @Volatile
    private var activeMediaControllerRef: WeakReference<MediaController>? = null

    @Volatile
    var currentRules: List<NotificationFilterRule> = emptyList()

    internal fun attachService(service: LauncherNotificationService) {
        serviceRef = WeakReference(service)
        _isConnected.value = true
    }

    internal fun detachService() {
        serviceRef = null
        activeMediaControllerRef = null
        _isConnected.value = false
        _notifications.value = emptyList()
        _activeNotificationCount.value = 0
        _activeMedia.value = null
    }

    internal fun publishNotifications(list: List<LauncherNotification>) {
        _notifications.value = list
        _activeNotificationCount.value = list.size
    }

    internal fun publishMedia(state: ActiveMediaState?, controller: MediaController?) {
        activeMediaControllerRef = controller?.let { WeakReference(it) }
        _activeMedia.value = state
    }

    fun dismissNotification(key: String) {
        try {
            serviceRef?.get()?.cancelNotification(key)
        } catch (_: Exception) {}
    }

    fun openNotification(notification: LauncherNotification): Boolean {
        val intent = notification.contentIntent ?: return false
        return try {
            intent.send()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun triggerAction(action: NotificationActionInfo): Boolean {
        return try {
            action.pendingIntent.send()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun sendInlineReply(context: Context, notification: LauncherNotification, replyText: String): Boolean {
        val reply = notification.replyAction ?: return false
        val trimmed = replyText.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val fillInIntent = Intent()
            val results = Bundle().apply {
                putCharSequence(reply.remoteInputKey, trimmed)
            }
            RemoteInput.addResultsToIntent(arrayOf(reply.remoteInput), fillInIntent, results)
            reply.pendingIntent.send(context.applicationContext, 0, fillInIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun togglePlayPause() {
        val controller = activeMediaControllerRef?.get() ?: return
        val isPlaying = _activeMedia.value?.isPlaying == true
        try {
            if (isPlaying) controller.transportControls.pause() else controller.transportControls.play()
        } catch (_: Exception) {}
    }

    fun skipNext() {
        try {
            activeMediaControllerRef?.get()?.transportControls?.skipToNext()
        } catch (_: Exception) {}
    }

    fun skipPrevious() {
        try {
            activeMediaControllerRef?.get()?.transportControls?.skipToPrevious()
        } catch (_: Exception) {}
    }

    fun openMediaApp(context: Context) {
        val controller = activeMediaControllerRef?.get()
        try {
            val sessionIntent = controller?.sessionActivity
            if (sessionIntent != null) {
                sessionIntent.send()
                return
            }
        } catch (_: Exception) {}
        val pkg = _activeMedia.value?.packageName ?: return
        try {
            val launch = context.applicationContext.packageManager.getLaunchIntentForPackage(pkg)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launch != null) {
                context.applicationContext.startActivity(launch)
            }
        } catch (_: Exception) {}
    }
}

fun openNotificationAccessSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {}
}

fun openHomeSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_HOME_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {}
}

class LauncherNotificationService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val appNameCache = ConcurrentHashMap<String, String>()
    private var refreshJob: Job? = null
    private var mediaSessionManager: MediaSessionManager? = null
    private var observedController: MediaController? = null

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            updateMediaFromController(observedController)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            updateMediaFromController(observedController)
        }

        override fun onSessionDestroyed() {
            refreshMediaSessions()
        }
    }

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        bindBestMediaController(controllers.orEmpty())
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationBridge.attachService(this)
        refreshNotificationsAsync()
        setupMediaObserver()
    }

    override fun onListenerDisconnected() {
        teardownMediaObserver()
        NotificationBridge.detachService()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        teardownMediaObserver()
        NotificationBridge.detachService()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) {
            serviceScope.launch {
                val mapped = mapNotification(sbn)
                if (mapped != null) {
                    val decision = NotificationFilterEngine.evaluate(
                        mapped.toFilterable(),
                        NotificationBridge.currentRules
                    )
                    if (decision.shouldAutoDismiss && !sbn.isOngoing) {
                        try {
                            cancelNotification(sbn.key)
                        } catch (_: Exception) {}
                    }
                }
                refreshNotificationsSnapshot()
            }
        } else {
            refreshNotificationsAsync()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshNotificationsAsync()
    }

    private fun refreshNotificationsAsync() {
        refreshJob?.cancel()
        refreshJob = serviceScope.launch {
            delay(200L)
            refreshNotificationsSnapshot()
        }
    }

    private fun refreshNotificationsSnapshot() {
        val raw = try {
            activeNotifications?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        val mapped = raw
            .mapNotNull { mapNotification(it) }
            .sortedByDescending { it.timestamp }

        NotificationBridge.publishNotifications(mapped)
    }

    private fun mapNotification(sbn: StatusBarNotification): LauncherNotification? {
        if (sbn.packageName == packageName) return null
        val notification = sbn.notification ?: return null
        val extras = notification.extras ?: Bundle.EMPTY

        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = bigText.ifEmpty {
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        }

        if (isGroupSummary && text.isEmpty()) return null
        if (title.isEmpty() && text.isEmpty()) return null

        val appName = resolveAppName(sbn.packageName)
        val replyAction = extractReplyAction(notification)
        val regularActions = extractRegularActions(notification)

        return LauncherNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            title = title.ifEmpty { appName },
            text = text,
            timestamp = sbn.postTime,
            isOngoing = sbn.isOngoing || (notification.flags and Notification.FLAG_NO_CLEAR) != 0,
            contentIntent = notification.contentIntent,
            replyAction = replyAction,
            actions = regularActions
        )
    }

    private fun extractReplyAction(notification: Notification): ReplyActionInfo? {
        val actions = notification.actions ?: return null
        for (action in actions) {
            val remoteInputs = action.remoteInputs ?: continue
            val input = remoteInputs.firstOrNull { it.allowFreeFormInput } ?: continue
            val pi = action.actionIntent ?: continue
            return ReplyActionInfo(
                actionTitle = action.title?.toString()?.ifBlank { "Balas" } ?: "Balas",
                remoteInputKey = input.resultKey,
                remoteInputLabel = input.label?.toString()?.ifBlank { "Tulis balasan..." } ?: "Tulis balasan...",
                pendingIntent = pi,
                remoteInput = input
            )
        }
        return null
    }

    private fun extractRegularActions(notification: Notification): List<NotificationActionInfo> {
        val actions = notification.actions ?: return emptyList()
        return actions.mapNotNull { action ->
            val hasFreeFormInput = action.remoteInputs?.any { it.allowFreeFormInput } == true
            if (hasFreeFormInput) return@mapNotNull null
            val pi = action.actionIntent ?: return@mapNotNull null
            val title = action.title?.toString()?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            NotificationActionInfo(title = title, pendingIntent = pi)
        }.take(3)
    }

    private fun resolveAppName(pkg: String): String {
        return appNameCache.getOrPut(pkg) {
            try {
                val appInfo = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(appInfo).toString()
            } catch (_: Exception) {
                pkg
            }
        }
    }

    private fun setupMediaObserver() {
        try {
            val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            mediaSessionManager = manager
            val component = ComponentName(this, LauncherNotificationService::class.java)
            manager.addOnActiveSessionsChangedListener(sessionsChangedListener, component)
            refreshMediaSessions()
        } catch (_: Exception) {
            NotificationBridge.publishMedia(null, null)
        }
    }

    private fun refreshMediaSessions() {
        try {
            val component = ComponentName(this, LauncherNotificationService::class.java)
            val controllers = mediaSessionManager?.getActiveSessions(component).orEmpty()
            bindBestMediaController(controllers)
        } catch (_: Exception) {
            NotificationBridge.publishMedia(null, null)
        }
    }

    private fun bindBestMediaController(controllers: List<MediaController>) {
        observedController?.unregisterCallback(mediaCallback)
        observedController = null

        val preferred = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PAUSED ||
                it.playbackState?.state == PlaybackState.STATE_BUFFERING
        }

        if (preferred == null) {
            NotificationBridge.publishMedia(null, null)
            return
        }

        observedController = preferred
        try {
            preferred.registerCallback(mediaCallback)
        } catch (_: Exception) {}
        updateMediaFromController(preferred)
    }

    private fun updateMediaFromController(controller: MediaController?) {
        if (controller == null) {
            NotificationBridge.publishMedia(null, null)
            return
        }
        val stateCode = controller.playbackState?.state ?: PlaybackState.STATE_NONE
        if (stateCode == PlaybackState.STATE_NONE || stateCode == PlaybackState.STATE_STOPPED) {
            NotificationBridge.publishMedia(null, null)
            return
        }
        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: resolveAppName(controller.packageName)
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty()

        NotificationBridge.publishMedia(
            state = ActiveMediaState(
                title = title,
                artist = artist,
                packageName = controller.packageName,
                isPlaying = stateCode == PlaybackState.STATE_PLAYING
            ),
            controller = controller
        )
    }

    private fun teardownMediaObserver() {
        try {
            observedController?.unregisterCallback(mediaCallback)
        } catch (_: Exception) {}
        observedController = null
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {}
        mediaSessionManager = null
    }
}
