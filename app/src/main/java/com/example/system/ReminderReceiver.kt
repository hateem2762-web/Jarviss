package com.example.system

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.R

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val message = intent.getStringExtra(EXTRA_REMINDER_MESSAGE)
            ?: intent.getStringExtra(EXTRA_MESSAGE)
            ?: "JARVIS Hatırlatıcı"
        val fallbackId = (System.currentTimeMillis() and 0x7FFF).toInt()
        val id = if (intent.hasExtra(EXTRA_REMINDER_ID)) {
            intent.getLongExtra(EXTRA_REMINDER_ID, fallbackId.toLong()).toInt()
        } else {
            intent.getIntExtra(EXTRA_ID, fallbackId)
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "JARVIS Hatırlatıcılar",
            NotificationManager.IMPORTANCE_HIGH
        )
        manager.createNotificationChannel(channel)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("JARVIS Hatırlatıcı")
            .setContentText(message)
            .setAutoCancel(true)
            .build()
        manager.notify(id, notification)
    }

    companion object {
        const val CHANNEL_ID = "jarvis_reminders"
        const val EXTRA_MESSAGE = "extra_message"
        const val EXTRA_ID = "extra_id"
        const val EXTRA_REMINDER_MESSAGE = "extra_reminder_message"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
    }
}
