package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.ActionLog
import com.example.data.model.ChatMessage
import com.example.data.model.ContactAlias
import com.example.data.model.Memory
import com.example.data.model.Reminder
import com.example.data.model.UserProfile
import com.example.data.model.UserSettings
import com.example.data.model.WhatsAppNotificationItem
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRaw(message: ChatMessage)

    @Query("DELETE FROM chat_messages WHERE id NOT IN (SELECT id FROM chat_messages ORDER BY timestamp DESC LIMIT 50)")
    suspend fun trimOldMessages()

    @Transaction
    suspend fun insert(message: ChatMessage) {
        insertRaw(message)
        trimOldMessages()
    }

    @Query("SELECT * FROM (SELECT * FROM chat_messages ORDER BY timestamp DESC LIMIT 50) ORDER BY timestamp ASC")
    fun getAllMessages(): Flow<List<ChatMessage>>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentMessages(limit: Int = 10): List<ChatMessage>

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface ActionLogDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRaw(log: ActionLog)

    @Query("DELETE FROM action_logs WHERE id NOT IN (SELECT id FROM action_logs ORDER BY timestamp DESC LIMIT 50)")
    suspend fun trimOldLogs()

    @Transaction
    suspend fun insert(log: ActionLog) {
        insertRaw(log)
        trimOldLogs()
    }

    @Query("SELECT * FROM action_logs ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentLogs(limit: Int = 50): Flow<List<ActionLog>>

    @Query("DELETE FROM action_logs")
    suspend fun clearAll()
}

@Dao
interface NotificationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: WhatsAppNotificationItem): Long

    @Query("SELECT COUNT(*) FROM whatsapp_notifications WHERE (sender = :sender AND messageText = :messageText AND timestamp BETWEEN :minTime AND :maxTime) OR (notificationKey = :key AND messageText = :messageText)")
    suspend fun existsRecent(sender: String, messageText: String, minTime: Long, maxTime: Long, key: String): Int

    @Query("DELETE FROM whatsapp_notifications WHERE timestamp < :cutoffTime")
    suspend fun deleteOlderThan(cutoffTime: Long)

    @Query("SELECT * FROM whatsapp_notifications ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentNotifications(limit: Int = 50): Flow<List<WhatsAppNotificationItem>>

    @Query("SELECT * FROM whatsapp_notifications ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getLatestList(limit: Int = 5): List<WhatsAppNotificationItem>

    @Query("SELECT * FROM whatsapp_notifications WHERE isPending = 1 ORDER BY timestamp ASC")
    suspend fun getPendingNotifications(): List<WhatsAppNotificationItem>

    @Query("SELECT * FROM whatsapp_notifications WHERE isPending = 1 AND sender = :sender ORDER BY timestamp ASC")
    suspend fun getPendingNotificationsBySender(sender: String): List<WhatsAppNotificationItem>

    @Query("UPDATE whatsapp_notifications SET isPending = 0 WHERE notificationKey = :key")
    suspend fun markKeyDismissed(key: String)

    @Query("UPDATE whatsapp_notifications SET isPending = 0 WHERE sender = :sender")
    suspend fun markSenderDismissed(sender: String)

    @Query("DELETE FROM whatsapp_notifications")
    suspend fun clearAll()
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM user_settings WHERE id = 1")
    fun getSettingsFlow(): Flow<UserSettings?>

    @Query("SELECT * FROM user_settings WHERE id = 1")
    suspend fun getSettings(): UserSettings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSettings(settings: UserSettings)
}

@Dao
interface UserProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = 1")
    fun getProfileFlow(): Flow<UserProfile?>

    @Query("SELECT * FROM user_profile WHERE id = 1")
    suspend fun getProfile(): UserProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProfile(profile: UserProfile)
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY timestamp DESC")
    fun getAllMemories(): Flow<List<Memory>>

    @Query("SELECT * FROM memories")
    suspend fun getAllList(): List<Memory>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(memory: Memory)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM memories")
    suspend fun deleteAll()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE done = 0 ORDER BY dateTime ASC")
    fun getActiveReminders(): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders WHERE done = 0")
    suspend fun getActiveList(): List<Reminder>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reminder: Reminder)

    @Query("UPDATE reminders SET done = 1 WHERE id = :id")
    suspend fun markDone(id: String)

    @Query("DELETE FROM reminders")
    suspend fun deleteAll()
}

@Dao
interface ContactAliasDao {
    @Query("SELECT * FROM contact_aliases")
    fun getAllAliases(): Flow<List<ContactAlias>>

    @Query("SELECT realName FROM contact_aliases WHERE alias = :alias")
    suspend fun getRealName(alias: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(alias: ContactAlias)

    @Query("DELETE FROM contact_aliases WHERE alias = :alias")
    suspend fun delete(alias: String)
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS user_profile (id INTEGER PRIMARY KEY NOT NULL, userName TEXT NOT NULL, nickname TEXT NOT NULL, city TEXT NOT NULL, tone TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS memories (id TEXT PRIMARY KEY NOT NULL, key TEXT NOT NULL, value TEXT NOT NULL, category TEXT NOT NULL, timestamp INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS reminders (id TEXT PRIMARY KEY NOT NULL, text TEXT NOT NULL, dateTime INTEGER NOT NULL, repeat TEXT NOT NULL, done INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS contact_aliases (alias TEXT PRIMARY KEY NOT NULL, realName TEXT NOT NULL)")
        // Also add saveHistory column to user_settings if table exists
        try {
            db.execSQL("ALTER TABLE user_settings ADD COLUMN saveHistory INTEGER NOT NULL DEFAULT 1")
        } catch (_: Exception) {}
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        try {
            db.execSQL("ALTER TABLE whatsapp_notifications ADD COLUMN isPending INTEGER NOT NULL DEFAULT 1")
        } catch (_: Exception) {}
        try {
            db.execSQL("ALTER TABLE whatsapp_notifications ADD COLUMN isVoiceNote INTEGER NOT NULL DEFAULT 0")
        } catch (_: Exception) {}
        try {
            db.execSQL("ALTER TABLE whatsapp_notifications ADD COLUMN durationSec INTEGER NOT NULL DEFAULT 0")
        } catch (_: Exception) {}
    }
}

@Database(
    entities = [
        ChatMessage::class,
        ActionLog::class,
        WhatsAppNotificationItem::class,
        UserSettings::class,
        UserProfile::class,
        Memory::class,
        Reminder::class,
        ContactAlias::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AdisDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun actionLogDao(): ActionLogDao
    abstract fun notificationDao(): NotificationDao
    abstract fun settingsDao(): SettingsDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun memoryDao(): MemoryDao
    abstract fun reminderDao(): ReminderDao
    abstract fun contactAliasDao(): ContactAliasDao

    companion object {
        @Volatile
        private var INSTANCE: AdisDatabase? = null

        fun getInstance(context: Context): AdisDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AdisDatabase::class.java,
                    "adis_assistant.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
