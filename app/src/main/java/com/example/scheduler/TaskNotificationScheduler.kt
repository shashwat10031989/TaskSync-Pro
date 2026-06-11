package com.example.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.model.Task
import com.example.receiver.TaskAlarmReceiver

object TaskNotificationScheduler {
    private const val TAG = "NotificationScheduler"

    /**
     * Schedules a local device alarm and reminder for a specific task if it's not completed
     * and its due date is in the future.
     */
    fun scheduleNotificationForTask(context: Context, task: Task) {
        if (task.isCompleted) {
            cancelNotificationForTask(context, task)
            return
        }

        val triggerTime = task.dueDate
        if (triggerTime <= System.currentTimeMillis()) {
            Log.d(TAG, "Task '${task.title}' due date is in the past ($triggerTime). Skipping scheduling.")
            return
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, TaskAlarmReceiver::class.java).apply {
            putExtra("task_id", task.id)
            putExtra("task_title", task.title)
            putExtra("task_desc", task.description)
            putExtra("push_enabled", task.notificationPreferences.pushEnabled)
            putExtra("whatsapp_enabled", task.notificationPreferences.whatsappEnabled)
            putExtra("email_enabled", task.notificationPreferences.emailEnabled)
            putExtra("priority", task.priority)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            task.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val canSchedule = alarmManager.canScheduleExactAlarms()
                if (canSchedule) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                } else {
                    alarmManager.set(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                }
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
            }
            Log.d(TAG, "Successfully scheduled reminder for task '${task.title}' at timestamp: $triggerTime")
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException working with exact alarms. Falling back to non-exact set.", e)
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule alarm for task '${task.title}'", e)
        }
    }

    /**
     * Cancels any active alarms scheduled for this specific task.
     */
    fun cancelNotificationForTask(context: Context, task: Task) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, TaskAlarmReceiver::class.java)

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            task.id.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )

        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            Log.d(TAG, "Cancelled alarm for task '${task.title}'")
        }
    }

    /**
     * Iterates over a list of tasks, purges old scheduled details, and sets new exact alarms
     * only for active, uncompleted, and future tasks. This connects local scheduling to Firestore sync.
     */
    fun rescheduleAllActiveTasks(context: Context, tasks: List<Task>) {
        Log.d(TAG, "Running bulk rescheduling for ${tasks.size} tasks")
        tasks.forEach { task ->
            if (task.isCompleted || task.dueDate <= System.currentTimeMillis()) {
                cancelNotificationForTask(context, task)
            } else {
                scheduleNotificationForTask(context, task)
            }
        }
    }
}
