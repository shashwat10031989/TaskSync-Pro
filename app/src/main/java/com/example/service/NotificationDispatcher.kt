package com.example.service

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object NotificationDispatcher {
    private const val TAG = "NotificationDispatcher"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val mediaType = "application/json; charset=utf-8".toMediaType()
    private val scope = CoroutineScope(Dispatchers.IO)

    // Optional webhook URLs can be defined here or persisted in shared preferences
    private const val DEFAULT_WEBHOOK_URL_PREF_KEY = "notification_webhook_url"

    /**
     * Dispatches scheduled alerts out to external API delivery integrations asynchronously
     */
    fun dispatchAlerts(
        context: Context,
        taskId: String,
        title: String,
        description: String,
        priority: String,
        whatsappEnabled: Boolean,
        emailEnabled: Boolean
    ) {
        if (!whatsappEnabled && !emailEnabled) return

        val sharedPrefs = context.getSharedPreferences("todo_tasks_prefs", Context.MODE_PRIVATE)
        val webhookUrl = sharedPrefs.getString(DEFAULT_WEBHOOK_URL_PREF_KEY, "")

        scope.launch {
            try {
                if (whatsappEnabled) {
                    dispatchWhatsApp(webhookUrl, taskId, title, description, priority)
                }
                if (emailEnabled) {
                    dispatchEmail(webhookUrl, taskId, title, description, priority)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed alert distribution channel delivery", e)
            }
        }
    }

    private suspend fun dispatchWhatsApp(
        configuredWebhook: String?,
        taskId: String,
        title: String,
        description: String,
        priority: String
    ) = withContext(Dispatchers.IO) {
        Log.d(TAG, "Initiating WhatsApp API alert dispatch for task '$title'")
        
        val payload = JSONObject().apply {
            put("event", "task_reminder_whatsapp")
            put("taskId", taskId)
            put("title", title)
            put("priority", priority)
            put("message", "⏰ *Task Reminder*: _${title}_\n\n$description\n\n*Priority*: $priority")
            put("timestamp", System.currentTimeMillis())
        }

        if (!configuredWebhook.isNullOrBlank()) {
            executePostRequest(configuredWebhook, payload.toString(), "WhatsApp")
        } else {
            // Log local simulated API response of standard HTTP gateway call
            Log.d(TAG, "WhatsApp simulation: Payload prepared and printed. To route to live twilio triggers, configure Notification Webhook URL in parameters. Data: $payload")
        }
    }

    private suspend fun dispatchEmail(
        configuredWebhook: String?,
        taskId: String,
        title: String,
        description: String,
        priority: String
    ) = withContext(Dispatchers.IO) {
        Log.d(TAG, "Initiating Email Gateway alert dispatch for task '$title'")

        val htmlBody = """
            <h3>⏰ Task Reminder: $title</h3>
            <p><strong>Description:</strong> $description</p>
            <p><strong>Priority Level:</strong> <span style="color: red;">$priority</span></p>
            <hr/>
            <p style="font-size: 11px; color: gray;">This alert was dispatched automatically by Tasks Workspace Cloud Sync.</p>
        """.trimIndent()

        val payload = JSONObject().apply {
            put("event", "task_reminder_email")
            put("taskId", taskId)
            put("title", title)
            put("priority", priority)
            put("htmlBody", htmlBody)
            put("timestamp", System.currentTimeMillis())
        }

        if (!configuredWebhook.isNullOrBlank()) {
            executePostRequest(configuredWebhook, payload.toString(), "Email")
        } else {
            Log.d(TAG, "Email simulation: Payload prepared and printed. Configure gateway URL for live relay. Data: $payload")
        }
    }

    private fun executePostRequest(url: String, jsonString: String, channel: String) {
        val requestBody = jsonString.toRequestBody(mediaType)
        val request = Request.Builder()
            .url(url)
            .post(requestBody)
            .addHeader("User-Agent", "WorkspaceToDoPushDispatcher")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Log.d(TAG, "Secure HTTP $channel alert successfully posted. Code: ${response.code}")
                } else {
                    Log.e(TAG, "Secure HTTP $channel alert failed with code ${response.code}: ${response.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Network connection error posting $channel alert to gateway", e)
        }
    }
}
