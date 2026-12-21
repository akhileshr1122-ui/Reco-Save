package com.haloapps.reco.capture

import android.app.Notification
import android.os.Build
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
 * Telegram, Instagram, Messenger and so on — as they are posted or updated. Chat apps post
 * MessagingStyle notifications that carry the full list of unread messages, so every message in a
 * bundle is saved. Apps switched off in More are skipped. (The class keeps its old name so
 * notification access already granted to Reco stays on.)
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
        val recording = System.currentTimeMillis() < app.prefs.layoutRecordUntil

        val skipReason = when {
            n.flags and Notification.FLAG_GROUP_SUMMARY != 0 -> "group summary"
            n.flags and Notification.FLAG_ONGOING_EVENT != 0 -> "ongoing"
            n.category in skippedCategories -> "category ${n.category}"
            else -> null
        }
        val items = if (skipReason != null) emptyList() else try {
            parse(Packages.label(this, pkg), pkg, n, channelOf(n))
        } catch (e: Exception) {
            android.util.Log.w("Reco", "could not read a notification from $pkg: ${e.javaClass.simpleName}")
            emptyList()
        }
        // While layouts are being recorded, keep a copy of each chat app's notifications too,
        // so the reader can be tuned to an app whose messages aren't being saved.
        if (recording && pkg in RECORDED) {
            val ctx = applicationContext
            app.appScope.launch { NotificationLog.record(ctx, pkg, n, items.size, skipReason) }
        }
        // Counts only (no message text), so "adb logcat -s Reco" shows what each app's notifications gave.
        android.util.Log.d(
            "Reco",
            "notification pkg=$pkg channel=${channelOf(n)} category=${n.category} skip=$skipReason found=${items.size} " +
                "template=${n.extras.getString(Notification.EXTRA_TEMPLATE)?.substringAfterLast('$')} " +
                "messages=${n.extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.size}",
        )
        if (items.isNotEmpty()) app.appScope.launch { app.store.saveNotification(items) }
        // A WhatsApp message may have come with a photo/video/voice note: look for new files shortly.
        if (Packages.isWhatsApp(pkg)) app.media.scanSoon()
    }

    companion object {
        private val skippedCategories = setOf(
            Notification.CATEGORY_CALL, Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_SERVICE, Notification.CATEGORY_MISSED_CALL,
        )

        /** Apps whose notifications are logged while layouts are recorded. */
        private val RECORDED: Set<String> = Packages.KNOWN.keys + Packages.PLAIN_CHAT

        /** Instagram usernames: letters, digits, dots and underscores, up to 30 characters. */
        private val igSenderText = Regex("^([A-Za-z0-9._]{1,30}):\\s+(.+)$", RegexOption.DOT_MATCHES_ALL)

        fun channelOf(n: Notification): String? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) n.channelId else null

        fun parse(app: String, pkg: String, n: Notification, channel: String? = channelOf(n)): List<NotifMessage> {
            val extras = n.extras
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.let(Text::cleanChat)

            // MessagingStyle first: the chat name and each message's sender and time are given exactly.
            // (This used to come after a check that dropped any notification titled with the app's own
            // name, which threw away chats from apps that title their notifications that way.)
            val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
            if (style != null && (style.messages.isNotEmpty() || style.historicMessages.isNotEmpty())) {
                val convTitle = style.conversationTitle?.toString()?.let(Text::cleanChat)?.takeIf { it.isNotEmpty() }
                val me = style.user.name?.toString()?.let(Text::clean)
                val all = style.historicMessages + style.messages
                return all.mapNotNull { m ->
                    val text = m.text?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val person = m.person ?: return@mapNotNull null // null person = your own message
                    // Some apps leave the sender's name empty in one-to-one chats: the chat is the sender.
                    val name = person.name?.toString()?.let(Text::clean)?.takeIf { it.isNotEmpty() }
                        ?: convTitle ?: title?.takeIf { it.isNotEmpty() && !it.equals(app, true) }
                        ?: return@mapNotNull null
                    if (me != null && name == me) return@mapNotNull null
                    val isGroup = convTitle != null && (style.isGroupConversation || convTitle != name)
                    val chat = if (isGroup) convTitle!! else (convTitle ?: Text.cleanChat(name))
                    val exact = m.timestamp > 0
                    NotifMessage(app, chat, name, text, if (exact) m.timestamp else n.`when`, isGroup, pkg, exact)
                }
            }

            // Plain notifications: WhatsApp, chat apps that only post messages (Messenger, Telegram…),
            // Instagram's Direct messages, or any notification the app itself marks as a message.
            // Anything else (promos, likes, updates, alarms) is not a chat.
            val isMessage = n.category == Notification.CATEGORY_MESSAGE
            val accepted = when {
                Packages.isWhatsApp(pkg) -> true
                pkg == Packages.INSTAGRAM -> isMessage || isInstagramDirect(channel)
                pkg == Packages.FACEBOOK || pkg == Packages.FACEBOOK_LITE -> isMessage || isFacebookChat(channel)
                pkg in Packages.PLAIN_CHAT -> true
                else -> isMessage
            }
            if (!accepted) return emptyList()
            if (title.isNullOrEmpty()) return emptyList()
            // "WhatsApp: 3 new messages" style summaries name the app, not a chat.
            if (title.equals(app, true) || title.equals("WhatsApp", true) || title.equals("WhatsApp Business", true)) {
                return emptyList()
            }

            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.map { it.toString() }?.filter { it.isNotBlank() }
            val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.takeIf { it.isNotBlank() }
            val plain = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }
            val texts = when {
                !lines.isNullOrEmpty() -> lines
                big != null -> listOf(big)
                plain != null -> listOf(plain)
                else -> emptyList()
            }

            // Instagram titles some Direct notifications with your own username and puts
            // "sender: message" in the text. The sender is the chat then.
            if (pkg == Packages.INSTAGRAM) {
                return texts.map { t ->
                    val m = igSenderText.matchEntire(t.trim())
                    if (m != null && !m.groupValues[1].equals(title, true)) {
                        val who = m.groupValues[1]
                        NotifMessage(app, who, who, m.groupValues[2], n.`when`, false, pkg, false)
                    } else {
                        NotifMessage(app, title, title, t, n.`when`, false, pkg, false)
                    }
                }
            }

            val (chat, sender, isGroup) = splitTitle(title)
            return texts.map { NotifMessage(app, chat, sender, it, n.`when`, isGroup, pkg, false) }
        }

        /** Instagram puts Direct messages and requests on channels named for Direct ("ig_direct…"). */
        fun isInstagramDirect(channel: String?): Boolean =
            channel != null && channel.contains("direct", ignoreCase = true) &&
                !channel.contains("call", ignoreCase = true)

        /** The Facebook app's chat notifications sit on channels named for messages or chats. */
        fun isFacebookChat(channel: String?): Boolean =
            channel != null && (channel.contains("messag", ignoreCase = true) || channel.contains("chat", ignoreCase = true)) &&
                !channel.contains("call", ignoreCase = true)

        /** Older WhatsApp builds titled group notifications "Sender @ Group". */
        private fun splitTitle(title: String): Triple<String, String?, Boolean> {
            val at = title.indexOf(" @ ")
            return if (at > 0) Triple(title.substring(at + 3), title.substring(0, at), true)
            else Triple(title, title, false)
        }
    }
}
