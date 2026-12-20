package com.haloapps.reco.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RecoDao {
    // ---------- messages: writes ----------

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(m: Message): Long

    @Query("SELECT * FROM messages WHERE app = :app AND chat = :chat AND minuteKey = :mk AND textNorm = :tn LIMIT 1")
    suspend fun findExact(app: String, chat: String, mk: String, tn: String): Message?

    /** Same chat, text and clock time on any day since [sinceKey]. Used when the date is not certain. */
    @Query(
        """SELECT * FROM messages WHERE app = :app AND chat = :chat AND textNorm = :tn
           AND substr(minuteKey, 9, 4) = :hhmm AND minuteKey >= :sinceKey
           ORDER BY sentAt DESC LIMIT 1"""
    )
    suspend fun findSimilar(app: String, chat: String, tn: String, hhmm: String, sinceKey: String): Message?

    @Query("UPDATE messages SET notifTs = :ts WHERE id = :id")
    suspend fun setNotifTs(id: Long, ts: Long)

    @Query("SELECT * FROM messages WHERE app = :app AND chat = :chat AND notifTs = :ts LIMIT 1")
    suspend fun findByNotifTs(app: String, chat: String, ts: Long): Message?

    @Query("SELECT * FROM messages WHERE app = :app AND chat = :chat AND minuteKey = :mk ORDER BY sentAt DESC, id DESC")
    suspend fun inMinute(app: String, chat: String, mk: String): List<Message>

    @Query(
        """SELECT * FROM messages WHERE app = :app AND chat = :chat
           AND substr(minuteKey, 9, 4) = :hhmm AND minuteKey >= :sinceKey
           ORDER BY sentAt DESC, id DESC"""
    )
    suspend fun inClockMinute(app: String, chat: String, hhmm: String, sinceKey: String): List<Message>

    /** Replaces the text with the edited version, keeping the first text it ever had. */
    @Query(
        """UPDATE messages SET originalText = COALESCE(originalText, text), text = :text, textNorm = :tn,
           dedupeKey = :key, edited = 1 WHERE id = :id"""
    )
    suspend fun markEdited(id: Long, text: String, tn: String, key: String)

    @Query("UPDATE messages SET deleted = 1, deletedAt = :at WHERE id = :id AND deleted = 0")
    suspend fun markDeleted(id: Long, at: Long): Int

    @Query("DELETE FROM messages WHERE app = :app AND chat = :chat")
    suspend fun deleteChat(app: String, chat: String)

    @Query("DELETE FROM messages")
    suspend fun clearMessages()

    // ---------- messages: reads ----------

    @Query(
        """SELECT app, MAX(pkg) AS pkg, chat, MAX(sentAt) AS lastAt, COUNT(*) AS total, SUM(deleted) AS deletedCount,
           (SELECT m2.text FROM messages m2 WHERE m2.app = m.app AND m2.chat = m.chat
             ORDER BY m2.sentAt DESC, m2.id DESC LIMIT 1) AS lastText,
           (SELECT m3.sender FROM messages m3 WHERE m3.app = m.app AND m3.chat = m.chat
             ORDER BY m3.sentAt DESC, m3.id DESC LIMIT 1) AS lastSender,
           MAX(isGroup) AS isGroup
           FROM messages m GROUP BY app, chat ORDER BY lastAt DESC"""
    )
    fun chats(): Flow<List<ChatSummary>>

    @Query("SELECT * FROM messages WHERE app = :app AND chat = :chat ORDER BY sentAt ASC, id ASC")
    fun messagesIn(app: String, chat: String): Flow<List<Message>>

    @Query("SELECT * FROM messages WHERE deleted = 1 ORDER BY deletedAt DESC")
    fun deletedMessages(): Flow<List<Message>>

    @Query(
        """SELECT * FROM messages WHERE text LIKE '%' || :q || '%' OR chat LIKE '%' || :q || '%'
           OR sender LIKE '%' || :q || '%' ORDER BY sentAt DESC LIMIT 300"""
    )
    fun search(q: String): Flow<List<Message>>

    @Query("SELECT DISTINCT pkg FROM messages WHERE pkg IS NOT NULL")
    fun savedPackages(): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM messages")
    fun messageCount(): Flow<Int>

    // ---------- media ----------

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMedia(m: MediaItem): Long

    @Query("SELECT * FROM media WHERE originalPath = :path LIMIT 1")
    suspend fun mediaByOriginal(path: String): MediaItem?

    @Query("SELECT * FROM media WHERE originalGone = 0 AND savedAt >= :since")
    suspend fun recentPresentMedia(since: Long): List<MediaItem>

    @Query("UPDATE media SET originalGone = 1, goneAt = :at WHERE id = :id")
    suspend fun markMediaGone(id: Long, at: Long)

    @Query("SELECT * FROM media ORDER BY originalModified DESC")
    fun media(): Flow<List<MediaItem>>

    @Query("SELECT * FROM media")
    suspend fun allMedia(): List<MediaItem>

    @Query("DELETE FROM media WHERE id = :id")
    suspend fun deleteMedia(id: Long)

    @Query("DELETE FROM media")
    suspend fun clearMedia()

    @Query("SELECT COUNT(*) FROM media")
    fun mediaCount(): Flow<Int>
}
