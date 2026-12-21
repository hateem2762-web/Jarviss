package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val isUser: Boolean,
    val text: String,
    val intentWire: String? = null,
    val target: String? = null,
    val minutes: Int? = null,
    val seconds: Int? = null,
    val actionMessage: String? = null,
    val actionStatus: String = "PENDING",
    val actionStatusDetail: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val message: String,
    val triggerAtMillis: Long,
    val minutesFromNow: Int? = null,
    val secondsFromNow: Int? = null,
    val durationLabel: String = "",
    val isCompleted: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "tap_coordinates")
data class TapCoordinateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profilePackageName: String,
    val profileName: String,
    val label: String,
    val xPercent: Float,
    val yPercent: Float,
    val xPx: Int,
    val yPx: Int,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "proactive_alerts")
data class ProactiveAlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourcePackage: String,
    val senderName: String,
    val originalMessage: String,
    val summary: String,
    val importanceScore: Int,
    val importanceReason: String,
    val draftReply: String,
    val messageTimestampMillis: Long,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val isDismissed: Boolean = false,
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val sourcePackage: String,
    val sourceAppName: String,
    val screenshotPath: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "scheduled_message_rules")
data class ScheduledMessageRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val targetAppName: String,
    val targetAppPackage: String,
    val recipientsCsv: String,
    val messageText: String,
    val triggerHour: Int,
    val triggerMinute: Int,
    val repeatDaily: Boolean,
    val isEnabled: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val nextTriggerAtMillis: Long = 0,
    val lastRunAtMillis: Long = 0,
    val lastStatus: String = "",
)

@Entity(tableName = "scheduled_message_logs")
data class ScheduledMessageLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ruleId: Long,
    val targetAppName: String,
    val recipientsSummary: String,
    val status: String,
    val detail: String,
    val executedAtMillis: Long,
)

@Dao
interface JarvisDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestampMillis ASC, id ASC")
    fun observeMessages(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(entity: ChatMessageEntity): Long

    @Query(
        "UPDATE chat_messages SET actionStatus = :status, actionStatusDetail = :detail WHERE id = :id"
    )
    suspend fun updateMessageActionStatus(id: Long, status: String, detail: String)

    @Query(
        "UPDATE chat_messages SET text = :text, actionStatus = :status, actionStatusDetail = :detail WHERE id = :id"
    )
    suspend fun updateMessageTextAndStatus(id: Long, text: String, status: String, detail: String)

    @Query("DELETE FROM chat_messages")
    suspend fun clearMessages()

    @Query("SELECT * FROM reminders ORDER BY isCompleted ASC, triggerAtMillis ASC")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(entity: ReminderEntity): Long

    @Query("UPDATE reminders SET isCompleted = :completed WHERE id = :id")
    suspend fun setReminderCompleted(id: Long, completed: Boolean)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteReminder(id: Long)

    @Query("SELECT * FROM tap_coordinates ORDER BY profileName ASC, label ASC")
    fun observeCoordinates(): Flow<List<TapCoordinateEntity>>

    @Query("SELECT * FROM tap_coordinates ORDER BY profileName ASC, label ASC")
    suspend fun getAllCoordinates(): List<TapCoordinateEntity>

    @Query("SELECT * FROM tap_coordinates WHERE profilePackageName = :packageName ORDER BY label ASC")
    suspend fun getCoordinatesForProfile(packageName: String): List<TapCoordinateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCoordinate(entity: TapCoordinateEntity): Long

    @Query("DELETE FROM tap_coordinates WHERE id = :id")
    suspend fun deleteCoordinate(id: Long)

    @Query("DELETE FROM tap_coordinates WHERE profilePackageName = :packageName AND LOWER(label) = LOWER(:label)")
    suspend fun deleteDuplicateCoordinateLabel(packageName: String, label: String)

    @Query("SELECT * FROM proactive_alerts WHERE isDismissed = 0 ORDER BY createdAtMillis DESC")
    fun observeActiveProactiveAlerts(): Flow<List<ProactiveAlertEntity>>

    @Query("SELECT * FROM proactive_alerts WHERE id = :id LIMIT 1")
    suspend fun getProactiveAlertById(id: Long): ProactiveAlertEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProactiveAlert(entity: ProactiveAlertEntity): Long

    @Query("UPDATE proactive_alerts SET draftReply = :draft WHERE id = :id")
    suspend fun updateProactiveDraft(id: Long, draft: String)

    @Query("UPDATE proactive_alerts SET isDismissed = 1 WHERE id = :id")
    suspend fun dismissProactiveAlert(id: Long)

    @Query("UPDATE proactive_alerts SET isDismissed = 1")
    suspend fun dismissAllProactiveAlerts()

    @Query("SELECT * FROM notes ORDER BY updatedAtMillis DESC, id DESC")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY updatedAtMillis DESC, id DESC")
    suspend fun getAllNotes(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: Long): NoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(entity: NoteEntity): Long

    @Query("UPDATE notes SET title = :title, content = :content, updatedAtMillis = :updatedAtMillis WHERE id = :id")
    suspend fun updateNote(id: Long, title: String, content: String, updatedAtMillis: Long)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNote(id: Long)

    @Query("SELECT * FROM scheduled_message_rules WHERE id = :id LIMIT 1")
    suspend fun getScheduledRuleById(id: Long): ScheduledMessageRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScheduledRule(entity: ScheduledMessageRuleEntity): Long

    @Query("SELECT * FROM scheduled_message_rules WHERE isEnabled = 1 ORDER BY nextTriggerAtMillis ASC")
    suspend fun getEnabledScheduledRules(): List<ScheduledMessageRuleEntity>

    @Query(
        "UPDATE scheduled_message_rules SET lastRunAtMillis = :lastRunAtMillis, lastStatus = :lastStatus, isEnabled = :isEnabled, nextTriggerAtMillis = :nextTriggerAtMillis WHERE id = :id"
    )
    suspend fun updateScheduledRuleStatus(
        id: Long,
        lastRunAtMillis: Long,
        lastStatus: String,
        isEnabled: Boolean,
        nextTriggerAtMillis: Long,
    )

    @Query("DELETE FROM scheduled_message_rules WHERE id = :id")
    suspend fun deleteScheduledRule(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScheduledLog(entity: ScheduledMessageLogEntity): Long

    @Query("SELECT * FROM scheduled_message_logs WHERE ruleId = :ruleId ORDER BY executedAtMillis DESC")
    suspend fun getScheduledLogs(ruleId: Long): List<ScheduledMessageLogEntity>
}

@Database(
    entities = [
        ChatMessageEntity::class,
        ReminderEntity::class,
        TapCoordinateEntity::class,
        ProactiveAlertEntity::class,
        NoteEntity::class,
        ScheduledMessageRuleEntity::class,
        ScheduledMessageLogEntity::class,
    ],
    version = 8,
    exportSchema = false,
)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun jarvisDao(): JarvisDao

    companion object {
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS scheduled_message_rules (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        targetAppName TEXT NOT NULL,
                        targetAppPackage TEXT NOT NULL,
                        recipientsCsv TEXT NOT NULL,
                        messageText TEXT NOT NULL,
                        triggerHour INTEGER NOT NULL,
                        triggerMinute INTEGER NOT NULL,
                        repeatDaily INTEGER NOT NULL,
                        isEnabled INTEGER NOT NULL,
                        createdAtMillis INTEGER NOT NULL,
                        nextTriggerAtMillis INTEGER NOT NULL,
                        lastRunAtMillis INTEGER NOT NULL,
                        lastStatus TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS scheduled_message_logs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        ruleId INTEGER NOT NULL,
                        targetAppName TEXT NOT NULL,
                        recipientsSummary TEXT NOT NULL,
                        status TEXT NOT NULL,
                        detail TEXT NOT NULL,
                        executedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        @Volatile
        private var INSTANCE: JarvisDatabase? = null

        fun getInstance(context: Context): JarvisDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JarvisDatabase::class.java,
                    "jarvis_local.db",
                )
                    .addMigrations(MIGRATION_7_8)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
