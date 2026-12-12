package com.example.data.local

import androidx.room.Database
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "call_history")
data class CallHistoryEntity(
    @PrimaryKey val callId: String,
    val peerPhone: String,
    val peerName: String,
    val direction: String, // OUTGOING, INCOMING, MISSED
    val callType: String,  // audio, video
    val timestamp: Long,
    val durationSeconds: Long
)

@Entity(tableName = "saved_contacts")
data class SavedContactEntity(
    @PrimaryKey val phoneNumber: String,
    val displayName: String,
    val countryCode: String,
    val updatedAt: Long
)

@Entity(tableName = "chat_threads")
data class ChatThreadEntity(
    @PrimaryKey val peerPhone: String,
    val peerName: String,
    val lastMessage: String,
    val lastTimestamp: Long,
    val unreadCount: Int
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val peerPhone: String,
    val senderPhone: String,
    val receiverPhone: String,
    val text: String,
    val timestamp: Long,
    val syncStatus: String // SYNCED, PENDING
)

@Dao
interface AloqaDao {
    @Query("SELECT * FROM call_history ORDER BY timestamp DESC")
    fun observeCallHistory(): Flow<List<CallHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCallHistory(entry: CallHistoryEntity)

    @Query("DELETE FROM call_history WHERE callId = :callId")
    suspend fun deleteCallHistory(callId: String)

    @Query("SELECT * FROM saved_contacts ORDER BY updatedAt DESC")
    fun observeSavedContacts(): Flow<List<SavedContactEntity>>

    @Query("SELECT * FROM saved_contacts WHERE phoneNumber = :phone LIMIT 1")
    suspend fun getSavedContact(phone: String): SavedContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavedContact(contact: SavedContactEntity)

    @Query("DELETE FROM saved_contacts WHERE phoneNumber = :phone")
    suspend fun deleteSavedContact(phone: String)

    @Query("SELECT * FROM chat_threads ORDER BY lastTimestamp DESC")
    fun observeChatThreads(): Flow<List<ChatThreadEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChatThread(thread: ChatThreadEntity)

    @Query("UPDATE chat_threads SET unreadCount = 0 WHERE peerPhone = :peerPhone")
    suspend fun markThreadRead(peerPhone: String)

    @Query("SELECT * FROM chat_messages WHERE peerPhone = :peerPhone ORDER BY timestamp ASC")
    fun observeMessagesForPeer(peerPhone: String): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: ChatMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(messages: List<ChatMessageEntity>)

    @Query("SELECT * FROM chat_messages WHERE syncStatus = 'PENDING' ORDER BY timestamp ASC")
    suspend fun getPendingMessages(): List<ChatMessageEntity>

    @Query("DELETE FROM call_history")
    suspend fun clearCallHistory()

    @Query("DELETE FROM chat_threads")
    suspend fun clearChatThreads()

    @Query("DELETE FROM chat_messages")
    suspend fun clearChatMessages()
}

@Database(
    entities = [
        CallHistoryEntity::class,
        SavedContactEntity::class,
        ChatThreadEntity::class,
        ChatMessageEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AloqaDatabase : RoomDatabase() {
    abstract fun aloqaDao(): AloqaDao
}
