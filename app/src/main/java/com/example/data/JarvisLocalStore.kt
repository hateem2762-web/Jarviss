package com.example.data

import android.content.Context
import com.example.model.ExecutionMode
import com.example.model.JarvisPreferences
import com.example.model.NoteItem
import com.example.model.ReminderItem
import org.json.JSONArray
import org.json.JSONObject

class JarvisLocalStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadPreferences(): JarvisPreferences {
        return JarvisPreferences(
            executionMode = ExecutionMode.fromKey(prefs.getString(KEY_EXECUTION_MODE, ExecutionMode.FOREGROUND.name)),
            commentaryIntervalSec = prefs.getInt(KEY_COMMENTARY_INTERVAL, 6).coerceIn(4, 15),
            speakReplies = prefs.getBoolean(KEY_SPEAK_REPLIES, true),
            autoExecuteActions = prefs.getBoolean(KEY_AUTO_EXECUTE, true),
            continuousCommentaryEnabled = prefs.getBoolean(KEY_CONTINUOUS_COMMENTARY, false),
            floatingBubbleEnabled = prefs.getBoolean(KEY_FLOATING_BUBBLE, true),
            wakeWordEnabled = prefs.getBoolean(KEY_WAKE_WORD, false),
            userContext = prefs.getString(KEY_USER_CONTEXT, "").orEmpty()
        )
    }

    fun savePreferences(preferences: JarvisPreferences) {
        prefs.edit()
            .putString(KEY_EXECUTION_MODE, preferences.executionMode.name)
            .putInt(KEY_COMMENTARY_INTERVAL, preferences.commentaryIntervalSec.coerceIn(4, 15))
            .putBoolean(KEY_SPEAK_REPLIES, preferences.speakReplies)
            .putBoolean(KEY_AUTO_EXECUTE, preferences.autoExecuteActions)
            .putBoolean(KEY_CONTINUOUS_COMMENTARY, preferences.continuousCommentaryEnabled)
            .putBoolean(KEY_FLOATING_BUBBLE, preferences.floatingBubbleEnabled)
            .putBoolean(KEY_WAKE_WORD, preferences.wakeWordEnabled)
            .putString(KEY_USER_CONTEXT, preferences.userContext)
            .apply()
    }

    fun loadNotes(): List<NoteItem> {
        val raw = prefs.getString(KEY_NOTES, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                NoteItem(
                    id = obj.getLong("id"),
                    title = obj.optString("title", "Not"),
                    content = obj.optString("content", ""),
                    modeUsed = ExecutionMode.fromKey(obj.optString("modeUsed", ExecutionMode.BACKGROUND.name)),
                    createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                    updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis())
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveNotes(notes: List<NoteItem>) {
        val arr = JSONArray()
        notes.forEach { note ->
            arr.put(
                JSONObject()
                    .put("id", note.id)
                    .put("title", note.title)
                    .put("content", note.content)
                    .put("modeUsed", note.modeUsed.name)
                    .put("createdAtMillis", note.createdAtMillis)
                    .put("updatedAtMillis", note.updatedAtMillis)
            )
        }
        prefs.edit().putString(KEY_NOTES, arr.toString()).apply()
    }

    fun addNote(title: String, content: String, mode: ExecutionMode): NoteItem {
        val now = System.currentTimeMillis()
        val item = NoteItem(
            id = now,
            title = title.ifBlank { "JARVIS Notu" },
            content = content,
            modeUsed = mode,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        val updated = listOf(item) + loadNotes()
        saveNotes(updated)
        return item
    }

    fun loadReminders(): List<ReminderItem> {
        val raw = prefs.getString(KEY_REMINDERS, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                ReminderItem(
                    id = obj.getLong("id"),
                    message = obj.optString("message", "Hatırlatıcı"),
                    triggerAtMillis = obj.optLong("triggerAtMillis", System.currentTimeMillis()),
                    isDone = obj.optBoolean("isDone", false),
                    durationLabel = obj.optString("durationLabel", "")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveReminders(reminders: List<ReminderItem>) {
        val arr = JSONArray()
        reminders.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("message", item.message)
                    .put("triggerAtMillis", item.triggerAtMillis)
                    .put("isDone", item.isDone)
                    .put("durationLabel", item.durationLabel)
            )
        }
        prefs.edit().putString(KEY_REMINDERS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_local_store"
        private const val KEY_EXECUTION_MODE = "execution_mode"
        private const val KEY_COMMENTARY_INTERVAL = "commentary_interval_sec"
        private const val KEY_SPEAK_REPLIES = "speak_replies"
        private const val KEY_AUTO_EXECUTE = "auto_execute_actions"
        private const val KEY_CONTINUOUS_COMMENTARY = "continuous_commentary"
        private const val KEY_FLOATING_BUBBLE = "floating_bubble_enabled"
        private const val KEY_WAKE_WORD = "wake_word_enabled"
        private const val KEY_USER_CONTEXT = "user_context"
        private const val KEY_NOTES = "notes_json"
        private const val KEY_REMINDERS = "reminders_json"
    }
}
