package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_sessions ORDER BY isPinned DESC, lastTimestamp DESC")
    fun observeAllSessions(): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_sessions ORDER BY isPinned DESC, lastTimestamp DESC")
    suspend fun getAllSessionsOnce(): List<ChatSessionEntity>

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId LIMIT 1")
    fun observeSession(sessionId: String): Flow<ChatSessionEntity?>

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): ChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ChatSessionEntity)

    @Query("UPDATE chat_sessions SET unreadCount = 0 WHERE id = :sessionId")
    suspend fun clearUnread(sessionId: String)

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    fun observeMessagesForSession(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId AND id > :sinceId ORDER BY id ASC")
    suspend fun getMessagesSince(sessionId: String, sinceId: Long): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentMessages(sessionId: String, limit: Int = 100): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, id ASC")
    suspend fun getAllMessagesOnce(): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageById(messageId: Long): ChatMessageEntity?

    @Query("SELECT * FROM chat_messages WHERE type IN ('IMAGE', 'FILE', 'APK') AND localFilePath IS NOT NULL ORDER BY timestamp DESC")
    fun observeAllMediaAndFiles(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE textContent LIKE '%' || :query || '%' OR fileName LIKE '%' || :query || '%' ORDER BY timestamp DESC LIMIT 100")
    fun searchMessages(query: String): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("UPDATE chat_messages SET status = :status, transferSpeedBytesPerSec = :speedBps WHERE id = :messageId")
    suspend fun updateMessageStatus(messageId: Long, status: String, speedBps: Long)

    @Query("UPDATE chat_messages SET textContent = :newText WHERE id = :messageId")
    suspend fun updateMessageText(messageId: Long, newText: String)

    @Query("DELETE FROM chat_messages WHERE id = :messageId")
    suspend fun deleteMessageById(messageId: Long)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun clearMessagesForSession(sessionId: String)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId AND isPinned = 0")
    suspend fun deleteUnpinnedSession(sessionId: String)

    @Query("SELECT COALESCE(SUM(fileSizeBytes), 0) FROM chat_messages WHERE type IN ('IMAGE', 'FILE', 'APK')")
    fun observeTotalTransferredBytes(): Flow<Long>

    @Query("SELECT COUNT(*) FROM chat_messages")
    fun observeTotalMessageCount(): Flow<Int>
}
