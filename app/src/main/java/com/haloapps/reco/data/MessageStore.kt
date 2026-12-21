package com.haloapps.reco.data

import android.content.Context
import com.haloapps.reco.capture.Alerts
import com.haloapps.reco.capture.ScreenChat
import com.haloapps.reco.util.Packages
import com.haloapps.reco.util.Permissions
import com.haloapps.reco.util.Text
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A message pulled from a chat app's notification. */
data class NotifMessage(
    val app: String,
    val chat: String,
    val sender: String?,
    val text: String,
    val timestamp: Long,
    val isGroup: Boolean,
    val pkg: String? = null,
    /** The timestamp is the message's own (MessagingStyle), not the notification's. */
    val exactTs: Boolean = false,
)

/** A message parsed from a WhatsApp "Export chat" .txt file. */
data class ImportMessage(
    val app: String,
    val chat: String,
    val sender: String?,
    val text: String,
    val timestamp: Long,
    val isGroup: Boolean,
    val isDeletedMarker: Boolean,
)

/** A text from the phone's SMS inbox (or straight from the network as it arrives). */
data class SmsItem(
    val chat: String,
    val text: String,
    val timestamp: Long,
    val outgoing: Boolean,
    val pkg: String?,
)

data class ImportResult(val added: Int, val deletedFlagged: Int, val skipped: Int)

/**
 * Single place that writes messages, so the notification capture and the export import
 * share one timeline and never create duplicates of the same message.
 */
class MessageStore(private val context: Context, private val dao: RecoDao) {
    private val lock = Mutex()

    suspend fun saveNotification(items: List<NotifMessage>) = lock.withLock {
        val smsOn = Permissions.smsAccess(context)
        var added = 0
        for (n in items) {
            val text = Text.clean(n.text)
            if (text.isEmpty() || Text.isNoise(text) || Text.isOwnDeletedMarker(text)) continue
            // With SMS access on, texts are saved from the inbox; skip the notification copy of the same text.
            if (smsOn && n.pkg in Packages.SMS_APPS &&
                dao.countSmsNear(n.chat, Text.norm(text), n.timestamp - NEAR_MS, n.timestamp + NEAR_MS) > 0
            ) continue
            if (Text.isDeletedMarker(text)) {
                markDeletedFromNotification(n)
                continue
            }
            val tn = Text.norm(text)
            val mk = Text.minuteKey(n.timestamp)
            val existing = dao.findExact(n.app, n.chat, mk, tn)
            if (existing != null) {
                if (existing.notifTs == null) dao.setNotifTs(existing.id, n.timestamp)
                continue
            }
            // WhatsApp keeps a message's exact timestamp when the sender edits it, so a new text with
            // the same timestamp is an edit: update that message and keep its first text.
            if (n.exactTs && Packages.isWhatsApp(n.pkg)) {
                val same = dao.findByNotifTs(n.app, n.chat, n.timestamp)
                if (same != null && !same.deleted && same.textNorm != tn) {
                    runCatching { dao.markEdited(same.id, text, tn, key(n.app, n.chat, mk, tn)) }
                    continue
                }
            }
            dao.insert(
                Message(
                    app = n.app, chat = n.chat, sender = n.sender, text = text, textNorm = tn,
                    sentAt = n.timestamp, notifTs = n.timestamp, minuteKey = mk, source = "notification",
                    isGroup = n.isGroup, savedAt = System.currentTimeMillis(),
                    dedupeKey = key(n.app, n.chat, mk, tn), pkg = n.pkg,
                )
            )
            added++
        }
        android.util.Log.d("Reco", "saved $added of ${items.size} from ${items.firstOrNull()?.pkg}")
    }

    /** Saves texts from the SMS inbox. Returns how many were new. */
    suspend fun saveSms(items: List<SmsItem>): Int = lock.withLock {
        var added = 0
        for (s in items) {
            val text = Text.clean(s.text)
            if (text.isEmpty()) continue
            val tn = Text.norm(text)
            val from = s.timestamp - NEAR_MS
            val to = s.timestamp + NEAR_MS
            if (dao.findSmsNear(s.chat, tn, s.outgoing, from, to) != null) continue
            val mk = Text.minuteKey(s.timestamp)
            val id = dao.insert(
                Message(
                    app = SMS_APP, chat = s.chat, sender = if (s.outgoing) null else s.chat, text = text, textNorm = tn,
                    sentAt = s.timestamp, notifTs = null, minuteKey = mk, source = "sms", isGroup = false,
                    savedAt = System.currentTimeMillis(),
                    dedupeKey = "sms|${if (s.outgoing) "out" else "in"}|${Text.norm(s.chat)}|${s.timestamp}|$tn",
                    pkg = s.pkg, outgoing = s.outgoing,
                )
            )
            if (id >= 0) {
                added++
                if (!s.outgoing) dao.deleteNotificationCopies(Packages.SMS_APPS.toList(), s.chat, tn, from, to)
            }
        }
        added
    }

    /**
     * Saves messages read off a chat screen. Screen times are to the minute, so a message already saved
     * from a notification (same chat, text and minute) is skipped; without a visible date it is matched
     * on clock time over the last week.
     */
    suspend fun saveScreen(app: String, chat: ScreenChat) = lock.withLock {
        val isGroup = dao.chatIsGroup(app, chat.chat) ?: false
        val smsApp = chat.pkg in Packages.SMS_APPS
        val weekAgoKey = Text.minuteKey(System.currentTimeMillis() - 7 * DAY_MS)
        for (s in chat.messages) {
            val text = Text.clean(s.text)
            if (text.isEmpty() || Text.isNoise(text) || Text.isOwnDeletedMarker(text)) continue
            val mk = Text.minuteKey(s.time)
            val hhmm = Text.hhmm(mk)
            if (Text.isDeletedMarker(text)) {
                if (s.outgoing) continue
                val target = (if (s.dateKnown) dao.inMinute(app, chat.chat, mk) else dao.inClockMinute(app, chat.chat, hhmm, weekAgoKey))
                    .firstOrNull { !it.deleted && !it.outgoing }
                if (target != null) markDeleted(target, alert = true)
                continue
            }
            val tn = Text.norm(text)
            // Samsung/Google Messages: plain texts are already saved from the SMS inbox.
            if (smsApp) {
                val from = if (s.dateKnown) s.time - NEAR_MS else s.time - 8 * DAY_MS
                if (dao.countSmsText(tn, s.outgoing, from, s.time + 60_000 + NEAR_MS) > 0) continue
            }
            val existing = if (s.dateKnown) dao.findExact(app, chat.chat, mk, tn)
            else dao.findSimilar(app, chat.chat, tn, hhmm, weekAgoKey)
            if (existing != null) continue
            dao.insert(
                Message(
                    app = app, chat = chat.chat,
                    sender = if (s.outgoing) null else s.sender ?: if (isGroup) null else chat.chat,
                    text = text, textNorm = tn, sentAt = s.time, notifTs = null, minuteKey = mk, source = "screen",
                    isGroup = isGroup, savedAt = System.currentTimeMillis(),
                    dedupeKey = "screen|${if (s.outgoing) "out" else "in"}|" + key(app, chat.chat, mk, tn),
                    pkg = chat.pkg, outgoing = s.outgoing,
                )
            )
        }
    }

    private suspend fun markDeletedFromNotification(n: NotifMessage) {
        // WhatsApp keeps the original timestamp when it swaps the text for "This message was deleted".
        val target = dao.findByNotifTs(n.app, n.chat, n.timestamp)
            ?: dao.inMinute(n.app, n.chat, Text.minuteKey(n.timestamp)).firstOrNull { !it.deleted && it.notifTs == null }
            ?: return
        if (!target.deleted) markDeleted(target, alert = true)
    }

    /**
     * Merges an exported chat. Messages already saved from notifications are matched by
     * chat + minute + text and skipped, so importing never duplicates them. A message that was
     * already deleted when the chat was exported is flagged, with no alert (it is old news).
     */
    suspend fun import(items: List<ImportMessage>): ImportResult = lock.withLock {
        var added = 0
        var flagged = 0
        var skipped = 0
        for (m in items) {
            val text = Text.clean(m.text)
            if (text.isEmpty() || Text.isOwnDeletedMarker(text)) {
                skipped++; continue
            }
            val tn = Text.norm(text)
            val mk = Text.minuteKey(m.timestamp)
            if (m.isDeletedMarker) {
                val cand = dao.inMinute(m.app, m.chat, mk).firstOrNull { !it.deleted }
                if (cand != null && markDeleted(cand, alert = false)) flagged++ else skipped++
                continue
            }
            if (dao.findExact(m.app, m.chat, mk, tn) != null) {
                skipped++; continue
            }
            val id = dao.insert(
                Message(
                    app = m.app, chat = m.chat, sender = m.sender, text = text, textNorm = tn,
                    sentAt = m.timestamp, notifTs = null, minuteKey = mk, source = "import",
                    isGroup = m.isGroup, savedAt = System.currentTimeMillis(),
                    dedupeKey = key(m.app, m.chat, mk, tn),
                    pkg = if (m.app == "Business") Packages.BUSINESS else Packages.WHATSAPP,
                )
            )
            if (id >= 0) added++ else skipped++
        }
        ImportResult(added, flagged, skipped)
    }

    private suspend fun markDeleted(m: Message, alert: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (dao.markDeleted(m.id, now) > 0) {
            if (alert) Alerts.deletedMessage(context, m.copy(deleted = true, deletedAt = now))
            return true
        }
        return false
    }

    companion object {
        const val SMS_APP = "SMS"
        /** Same text within this window counts as the same SMS. */
        const val NEAR_MS = 3 * 60 * 1000L
        private const val DAY_MS = 24L * 60 * 60 * 1000
    }

    private fun key(app: String, chat: String, mk: String, tn: String) = "$app|${Text.norm(chat)}|$mk|$tn"
}
