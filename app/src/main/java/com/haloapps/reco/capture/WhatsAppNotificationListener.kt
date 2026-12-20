package com.haloapps.reco.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.haloapps.reco.RecoApp
import com.haloapps.reco.data.NotifMessage
import com.haloapps.reco.util.Packages
import com.haloapps.reco.util.Text
import kotlinx.coroutines.launch

/**
 * Reads chat notifications from every messaging app — WhatsApp, SMS (Samsung / Google Messages),
 * Telegram, Instagram and so on — as they are posted or updated. Chat apps post MessagingStyle
 * notifications that carry the full list of unread messages, so every message in a bundle is saved.
 * Apps switched off in More are skipped. (The class keeps its old name so notification access
 * already granted to Reco stays on.)
 */
class WhatsAppNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        try {
            activeNotifications?.forEach { handle(it) }
        } catch (_: Exception) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        handle(sbn)
    }

    private fun handle(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        val app = RecoApp.instance
        if (pkg in app.prefs.blockedApps) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (n.category in skippedCategories) return

        val items = try {
            parse(Packages.label(this, pkg), pkg, n)
        } catch (_: Exception) {
            emptyList()
        }
        if (items.isNotEmpty()) app.appScope.launch { app.store.saveNotification(items) }
        // A WhatsApp message may have come with a photo/video/voice note: look for new files shortly.
        if (Packages.isWhatsApp(pkg)) app.media.scanSoon()
    }

    companion object {
        private val skippedCategories = setOf(
            Notification.CATEGORY_CALL, Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_SERVICE, Notification.CATEGORY_MISSED_CALL,
        )

        fun parse(app: String, pkg: String, n: Notification): List<NotifMessage> {
            val extras = n.extras
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.let(Text::cleanChat)
            if (title != null && (title.equals(app, true) || title.equals("WhatsApp", true) ||
                    title.equals("WhatsApp Business", true))) {
                return emptyList()
            }

            val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
            if (style != null) {
                val convTitle = style.conversationTitle?.toString()?.let(Text::cleanChat)?.takeIf { it.isNotEmpty() }
                val me = style.user.name?.toString()
                val all = style.historicMessages + style.messages
                return all.mapNotNull { m ->
                    val text = m.text?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val person = m.person ?: return@mapNotNull null // null person = your own message
                    val name = person.name?.toString()?.let(Text::clean)?.takeIf { it.isNotEmpty() }
                        ?: return@mapNotNull null
                    if (me != null && name == me) return@mapNotNull null
                    val isGroup = convTitle != null && (style.isGroupConversation || convTitle != name)
                    val chat = if (isGroup) convTitle!! else (convTitle ?: Text.cleanChat(name))
                    val exact = m.timestamp > 0
                    NotifMessage(app, chat, name, text, if (exact) m.timestamp else n.`when`, isGroup, pkg, exact)
                }
            }

            // Fallback for notifications without MessagingStyle: only WhatsApp, or a notification the
            // app itself marks as a message. Anything else (promos, updates, alarms) is not a chat.
            if (!Packages.isWhatsApp(pkg) && n.category != Notification.CATEGORY_MESSAGE) return emptyList()
            if (title.isNullOrEmpty()) return emptyList()
            val (chat, sender, isGroup) = splitTitle(title)
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.map { it.toString() }?.filter { it.isNotBlank() }
            val texts = if (!lines.isNullOrEmpty()) lines
            else listOfNotNull(extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() })
            return texts.map { NotifMessage(app, chat, sender, it, n.`when`, isGroup, pkg, false) }
        }

        /** Older WhatsApp builds titled group notifications "Sender @ Group". */
        private fun splitTitle(title: String): Triple<String, String?, Boolean> {
            val at = title.indexOf(" @ ")
            return if (at > 0) Triple(title.substring(at + 3), title.substring(0, at), true)
            else Triple(title, title, false)
        }
    }
}
