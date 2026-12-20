package com.haloapps.reco.data

import android.content.Context
import com.haloapps.reco.capture.Alerts
import com.haloapps.reco.util.Packages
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

data class ImportResult(val added: Int, val deletedFlagged: Int, val skipped: Int)

/**
 * Single place that writes messages, so the notification capture and the export import
 * share one timeline and never create duplicates of the same message.
 */
class MessageStore(private val context: Context, private val dao: RecoDao) {
    private val lock = Mutex()

    suspend fun saveNotification(items: List<NotifMessage>) = lock.withLock {
        for (n in items) {
            val text = Text.clean(n.text)
            if (text.isEmpty() || Text.isNoise(text) || Text.isOwnDeletedMarker(text)) continue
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

    private fun key(app: String, chat: String, mk: String, tn: String) = "$app|${Text.norm(chat)}|$mk|$tn"
}
