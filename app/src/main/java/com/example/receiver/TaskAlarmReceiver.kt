package com.example.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MainActivity
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

class TaskAlarmReceiver : BroadcastReceiver() {
    companion object {
        const val CHANNEL_ID = "task_reminders_channel"
        const val CHANNEL_NAME = "Task Reminders & Alerts"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("task_title") ?: "Task Reminder"
        val description = intent.getStringExtra("task_desc") ?: ""
        val pushEnabled = intent.getBooleanExtra("push_enabled", true)
        val whatsappEnabled = intent.getBooleanExtra("whatsapp_enabled", false)
        val emailEnabled = intent.getBooleanExtra("email_enabled", false)
        val priority = intent.getStringExtra("priority") ?: "Medium"

        Log.d("TaskAlarmReceiver", "Alarm triggered for: $title, push=$pushEnabled, whatsapp=$whatsappEnabled, email=$emailEnabled")

        // Trigger local notification if push alert enabled
        if (pushEnabled) {
            triggerNotification(context, title, description, priority, whatsappEnabled, emailEnabled)
        }

        // Handle WhatsApp & Email notifications via dispatch service
        com.example.service.NotificationDispatcher.dispatchAlerts(
            context = context,
            taskId = intent.getStringExtra("task_id") ?: "",
            title = title,
            description = description,
            priority = priority,
            whatsappEnabled = whatsappEnabled,
            emailEnabled = emailEnabled
        )

        val activeChannels = mutableListOf<String>()
        if (whatsappEnabled) activeChannels.add("WhatsApp")
        if (emailEnabled) activeChannels.add("Email")

        if (activeChannels.isNotEmpty()) {
            val alertMsg = "Reminders delivered via: ${activeChannels.joinToString(" and ")} for '$title'"
            Toast.makeText(context, alertMsg, Toast.LENGTH_LONG).show()
        }
    }

    private fun triggerNotification(
        context: Context,
        title: String,
        description: String,
        priority: String,
        whatsappEnabled: Boolean,
        emailEnabled: Boolean
    ) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Create Channel for Android Oreo (API 26+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                this.description = "Alerts and alarms for due tasks"
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(channel)
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            title.hashCode(),
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Generate customized notification message with indicators
        val statusLine = buildString {
            append("Priority: $priority")
            if (whatsappEnabled) append(" | WA Active \u2705")
            if (emailEnabled) append(" | Email Sent \uD83D\uDCE7")
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("⏰ Task Alarm: $title")
            .setContentText(description.ifEmpty { "This task is now due!" })
            .setStyle(NotificationCompat.BigTextStyle()
                .setBigContentTitle("⏰ Task: $title")
                .bigText("$description\n\n$statusLine"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        try {
            // Check POST_NOTIFICATIONS permission dynamically on API 33+
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    Log.e("TaskAlarmReceiver", "POST_NOTIFICATIONS permission not granted. Cannot post notification.")
                    return
                }
            }
            notificationManager.notify(title.hashCode(), builder.build())
        } catch (e: SecurityException) {
            Log.e("TaskAlarmReceiver", "Failed to post notification", e)
        }
    }
}
