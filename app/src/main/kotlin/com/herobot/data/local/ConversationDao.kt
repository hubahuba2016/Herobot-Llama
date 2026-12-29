package com.herobot.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {

    @Query(
        """
        SELECT s.*,
               (SELECT COUNT(*) FROM conversation_messages m WHERE m.sessionId = s.id) AS messageCount,
               (SELECT text FROM conversation_messages m WHERE m.sessionId = s.id ORDER BY m.clientTimestampMillis DESC LIMIT 1) AS lastPreview
        FROM conversation_sessions s
        WHERE s.userId = :userId
        ORDER BY s.updatedAtMillis DESC
        """
    )
    fun observeSessions(userId: String): Flow<List<ConversationSessionSummary>>

    @Query(
        """
        SELECT * FROM conversation_messages
        WHERE sessionId = :sessionId AND userId = :userId
        ORDER BY clientTimestampMillis ASC, id ASC
        """
    )
    fun observeMessagesForSession(
        userId: String,
        sessionId: String
    ): Flow<List<ConversationMessageEntity>>

    @Query(
        """
        SELECT * FROM conversation_sessions
        WHERE id = :sessionId AND userId = :userId
        LIMIT 1
        """
    )
    suspend fun getSessionById(userId: String, sessionId: String): ConversationSessionEntity?

    @Query(
        """
        SELECT * FROM conversation_sessions s
        WHERE s.userId = :userId
        ORDER BY
            CASE WHEN EXISTS (
                SELECT 1 FROM conversation_messages m WHERE m.sessionId = s.id AND m.userId = :userId
            ) THEN 1 ELSE 0 END DESC,
            s.updatedAtMillis DESC
        LIMIT 1
        """
    )
    suspend fun getLatestSession(userId: String): ConversationSessionEntity?

    @Query(
        """
        SELECT * FROM conversation_messages
        WHERE sessionId = :sessionId AND userId = :userId
        ORDER BY clientTimestampMillis ASC, id ASC
        """
    )
    suspend fun getMessagesForSessionOnce(
        userId: String,
        sessionId: String
    ): List<ConversationMessageEntity>

    @Query(
        """
        SELECT COUNT(*) FROM conversation_messages
        WHERE userId = :userId
        """
    )
    fun observeTotalMessageCount(userId: String): Flow<Int>

    @Query(
        """
        SELECT m.sessionId AS sessionId,
               s.title AS sessionTitle,
               m.text AS text,
               m.senderType AS senderType,
               m.source AS source,
               m.clientTimestampMillis AS clientTimestampMillis
        FROM conversation_messages m
        INNER JOIN conversation_sessions s ON s.id = m.sessionId
        WHERE m.userId = :userId
          AND (
              m.text LIKE '%' || :query || '%'
              OR s.title LIKE '%' || :query || '%'
              OR COALESCE(m.modelId, '') LIKE '%' || :query || '%'
              OR COALESCE(m.roleTitle, '') LIKE '%' || :query || '%'
          )
        ORDER BY m.clientTimestampMillis DESC
        LIMIT :limit
        """
    )
    suspend fun searchMessagesAcrossRooms(
        userId: String,
        query: String,
        limit: Int = 80
    ): List<CrossSessionMessageRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ConversationSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: ConversationMessageEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessagesIgnoreDuplicates(messages: List<ConversationMessageEntity>)

    @Query("DELETE FROM conversation_messages WHERE sessionId = :sessionId AND userId = :userId")
    suspend fun clearMessagesInSession(userId: String, sessionId: String)

    @Query("DELETE FROM conversation_sessions WHERE id = :sessionId AND userId = :userId")
    suspend fun deleteSession(userId: String, sessionId: String)

    @Query(
        """
        SELECT m.sessionId AS sessionId,
               s.title AS sessionTitle,
               m.text AS text,
               m.senderType AS senderType,
               m.source AS source,
               m.clientTimestampMillis AS clientTimestampMillis
        FROM conversation_messages m
        INNER JOIN conversation_sessions s ON s.id = m.sessionId
        WHERE m.userId = :userId
          AND m.sessionId != :excludeSessionId
          AND (m.source IS NULL OR m.source != 'SYSTEM')
        ORDER BY m.clientTimestampMillis DESC
        LIMIT :limit
        """
    )
    suspend fun getRecentCrossSessionMessages(
        userId: String,
        excludeSessionId: String,
        limit: Int = 160
    ): List<CrossSessionMessageRow>
}
