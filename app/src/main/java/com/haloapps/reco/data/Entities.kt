package com.haloapps.reco.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["dedupeKey"], unique = true),
        Index(value = ["app", "chat"]),
        Index(value = ["deleted"]),
    ],
)
data class Message(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** App name used to group chats: "WhatsApp", "Business", "Messages", "Telegram"… */
    val app: String,
    /** Contact name for 1:1 chats, group name for groups. */
    val chat: String,
    /** Who sent it (useful in groups). */
    val sender: String?,
    val text: String,
    val textNorm: String,
    /** Best known send time. */
    val sentAt: Long,
    /** Exact timestamp WhatsApp put in the notification, used to match deletions. */
    val notifTs: Long?,
    /** yyyyMMddHHmm local time of sentAt. */
    val minuteKey: String,
    /** "notification" or "screen". */
    val source: String,
    val isGroup: Boolean,
    val deleted: Boolean = false,
    val deletedAt: Long? = null,
    val savedAt: Long,
    val dedupeKey: String,
    /** Package of the app the message came from (null only for very old rows). */
    val pkg: String? = null,
    /** The sender edited this message after Reco saved it. */
    @ColumnInfo(defaultValue = "0") val edited: Boolean = false,
    /** Text before the first edit. */
    val originalText: String? = null,
    /** A text you sent (from the SMS inbox). */
    @ColumnInfo(defaultValue = "0") val outgoing: Boolean = false,
)

@Entity(
    tableName = "media",
    indices = [Index(value = ["originalPath"], unique = true)],
)
data class MediaItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val app: String,
    val originalPath: String,
    val savedPath: String,
    val name: String,
    /** image, video, gif, voice, audio, document, other */
    val kind: String,
    val size: Long,
    val originalModified: Long,
    val savedAt: Long,
    /** The file disappeared from WhatsApp's folder after Reco copied it. */
    val originalGone: Boolean = false,
    val goneAt: Long? = null,
)

data class ChatSummary(
    val app: String,
    val pkg: String?,
    val chat: String,
    val lastAt: Long,
    val total: Int,
    val deletedCount: Int,
    val lastText: String?,
    val lastSender: String? = null,
    val isGroup: Boolean = false,
    val lastOutgoing: Boolean = false,
)
