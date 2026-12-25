package com.example.device

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

private const val NOTIF_TAG = "PulseNotifListener"
private const val PREFS_NAME = "pulseflow_listener_prefs"
private const val KEY_ALLOWED_PACKAGES = "allowed_packages"
private const val KEY_AUTO_READ_ENABLED = "auto_read_enabled"

data class InterceptedMessage(
    val id: String,
    val packageName: String,
    val appName: String,
    val sender: String,
    val text: String,
    val timestampMs: Long,
    val replyAction: Notification.Action? = null,
    val replyRemoteInput: RemoteInput? = null,
) {
    val canDirectReply: Boolean get() = replyAction != null && replyRemoteInput != null
}

object NotificationBridge {

    private val _incomingMessages = MutableSharedFlow<InterceptedMessage>(extraBufferCapacity = 16)
    val incomingMessages: SharedFlow<InterceptedMessage> = _incomingMessages.asSharedFlow()

    private val _interceptedCount = MutableStateFlow(0)
    val interceptedCount: StateFlow<Int> = _interceptedCount.asStateFlow()

    private val _listenerConnected = MutableStateFlow(false)
    val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()

    private val recentFingerprints = LinkedHashSet<String>()
    private val appLabels = mutableMapOf<String, String>()

    fun syncAllowedApps(context: Context, packagesToNames: Map<String, String>, enabled: Boolean = true) {
        appLabels.clear()
        appLabels.putAll(packagesToNames)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_ALLOWED_PACKAGES, packagesToNames.keys)
            .putBoolean(KEY_AUTO_READ_ENABLED, enabled)
            .apply()
    }

    fun isPackageAllowed(context: Context, packageName: String): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_AUTO_READ_ENABLED, true)) return false
        val allowed = prefs.getStringSet(KEY_ALLOWED_PACKAGES, emptySet()).orEmpty()
        return allowed.contains(packageName)
    }

    fun labelForPackage(packageName: String): String =
        appLabels[packageName] ?: when (packageName) {
            "com.facebook.katana" -> "Facebook"
            "com.facebook.orca" -> "Messenger"
            "com.google.android.apps.messaging" -> "Messages"
            "com.whatsapp" -> "WhatsApp"
            "com.instagram.android" -> "Instagram"
            "com.google.android.gm" -> "Gmail"
            "com.google.android.calendar" -> "Calendar"
            else -> packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }

    fun emitIntercepted(msg: InterceptedMessage) {
        val fingerprint = "${msg.packageName}|${msg.sender}|${msg.text.take(80)}"
        synchronized(recentFingerprints) {
            if (!recentFingerprints.add(fingerprint)) return
            if (recentFingerprints.size > 40) {
                val first = recentFingerprints.first()
                recentFingerprints.remove(first)
            }
        }
        _interceptedCount.value += 1
        _incomingMessages.tryEmit(msg)
    }

    fun setConnected(connected: Boolean) {
        _listenerConnected.value = connected
    }

    fun isNotificationAccessGranted(context: Context): Boolean {
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val target = ComponentName(context, PulseNotificationListenerService::class.java).flattenToString()
        val shortTarget = ComponentName(context, PulseNotificationListenerService::class.java).flattenToShortString()
        return flat.split(':').any { entry ->
            entry.equals(target, ignoreCase = true) || entry.equals(shortTarget, ignoreCase = true)
        }
    }

    fun openNotificationAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }

    fun sendDirectReply(context: Context, message: InterceptedMessage, replyText: String): Boolean {
        val action = message.replyAction ?: return false
        val remoteInput = message.replyRemoteInput ?: return false
        val cleanReply = replyText.trim()
        if (cleanReply.isEmpty()) return false
        return try {
            val fillInIntent = Intent()
            val results = Bundle().apply {
                putCharSequence(remoteInput.resultKey, cleanReply)
            }
            RemoteInput.addResultsToIntent(arrayOf(remoteInput), fillInIntent, results)
            action.actionIntent.send(context, 0, fillInIntent)
            true
        } catch (e: PendingIntent.CanceledException) {
            Log.w(NOTIF_TAG, "Reply PendingIntent cancelled", e)
            false
        } catch (e: Exception) {
            Log.e(NOTIF_TAG, "Direct reply failed", e)
            false
        }
    }
}

class PulseNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationBridge.setConnected(true)
        Log.d(NOTIF_TAG, "NotificationListenerService connected")
    }

    override fun onListenerDisconnected() {
        NotificationBridge.setConnected(false)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        if (sbn.isOngoing || (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (!NotificationBridge.isPackageAllowed(this, pkg)) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val plainText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val body = bigText.ifBlank { plainText }
        if (body.isBlank()) return

        var replyAction: Notification.Action? = null
        var replyRemoteInput: RemoteInput? = null
        notification.actions?.forEach { action ->
            val remoteInputs = action.remoteInputs
            if (remoteInputs != null && remoteInputs.isNotEmpty() && replyAction == null) {
                val input = remoteInputs.firstOrNull { it.allowFreeFormInput }
                if (input != null) {
                    replyAction = action
                    replyRemoteInput = input
                }
            }
        }

        val appLabel = NotificationBridge.labelForPackage(pkg)
        val combinedText = if (title.isNotBlank() && !title.equals(appLabel, ignoreCase = true)) {
            "$title: $body"
        } else {
            body
        }

        NotificationBridge.emitIntercepted(
            InterceptedMessage(
                id = "${sbn.key}_${sbn.postTime}",
                packageName = pkg,
                appName = appLabel,
                sender = title.ifBlank { appLabel },
                text = combinedText.take(600),
                timestampMs = sbn.postTime,
                replyAction = replyAction,
                replyRemoteInput = replyRemoteInput,
            )
        )
    }
}
