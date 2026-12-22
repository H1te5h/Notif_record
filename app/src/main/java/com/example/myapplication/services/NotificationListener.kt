
package com.example.myapplication.services

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

import com.example.myapplication.data.NotificationDatabase
import com.example.myapplication.data.NotificationRecord

import android.app.Notification
import android.content.ComponentName
import android.os.SystemClock

import android.util.Log

import com.example.myapplication.storage.Syncer
import com.example.myapplication.utils.AppExclusionManager
import com.example.myapplication.utils.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class NotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dao by lazy { NotificationDatabase.getDatabase(applicationContext).notificationDao() }

    // Only used to drop the *same* notification delivered twice within 2 s. Repeats later are kept.
    private val recent = HashMap<String, Long>()
    private val labels = ConcurrentHashMap<String, String>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "connected")
        // Pick up anything that is still in the tray (e.g. posted while we were disconnected).
        // The unique index makes this safe: already-saved ones are ignored.
        scope.launch {
            try {
                activeNotifications?.forEach { capture(it, dedupe = false) }
            } catch (e: Exception) {
                Log.w(TAG, "catch-up failed: ${e.message}")
            }
        }
        Syncer.request(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn != null) capture(sbn, dedupe = true)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.w(TAG, "disconnected, asking system to rebind")
        // Some phones drop listeners under memory pressure. This asks Android to reconnect us.
        requestRebind(ComponentName(this, NotificationListener::class.java))
        Syncer.request(applicationContext)
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private fun capture(sbn: StatusBarNotification, dedupe: Boolean) {
        val ctx = applicationContext
        if (!AppSettings.isRecording(ctx)) return

        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        if (AppExclusionManager.isAppExcluded(ctx, pkg)) return

        val n = sbn.notification ?: return
        // Group summaries ("5 new messages") and ongoing items (music player, downloads) are noise.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return

        val ex = n.extras ?: return
        // getCharSequence, not getString: many apps use styled text and getString() returns null for those.
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        var text = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        if (text.isNullOrBlank()) text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        if (text.isNullOrBlank()) text = ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n")
        val content = text?.trim().orEmpty().take(MAX_TEXT)

        if (title.isEmpty() && content.isEmpty()) return

        val hash = NotificationRecord.hashOf(title, content)
        if (dedupe) {
            val key = "$pkg|$hash"
            val now = SystemClock.elapsedRealtime()
            synchronized(recent) {
                val last = recent[key]
                recent[key] = now
                if (last != null && now - last < DUPLICATE_WINDOW_MS) return
                if (recent.size > 200) recent.entries.removeAll { now - it.value > 5_000 }
            }
        }

        val postTime = sbn.postTime
        scope.launch {
            try {
                val id = dao.insert(
                    NotificationRecord(
                        packageName = pkg,
                        title = title,
                        content = content,
                        dateTime = postTime,
                        appName = labelFor(pkg),
                        contentHash = hash
                    )
                )
                if (id != -1L) Syncer.request(ctx)
            } catch (e: Exception) {
                Log.e(TAG, "could not save notification: ${e.message}")
            }
        }
    }

    private fun labelFor(pkg: String): String = labels.getOrPut(pkg) {
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    private companion object {
        const val TAG = "NotifRecord"
        const val MAX_TEXT = 4000
        const val DUPLICATE_WINDOW_MS = 2_000L
    }
}