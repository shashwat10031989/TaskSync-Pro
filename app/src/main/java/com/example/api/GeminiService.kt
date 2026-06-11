package com.example.api

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object GeminiService {
    private const val TAG = "GeminiService"
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    // Gemini Models
    private const val MODEL_LITE = "gemini-3.1-flash-lite-preview"
    private const val MODEL_PRO = "gemini-3.1-pro-preview"

    data class SmartIdea(
        val title: String,
        val description: String,
        val priority: String,
        val suggestedDelayHours: Int,
        val pushEnabled: Boolean,
        val whatsappEnabled: Boolean,
        val emailEnabled: Boolean,
        val subtasks: List<String>
    )

    suspend fun optimizeTask(taskInput: String, useDeepThinking: Boolean): SmartIdea? = withContext(Dispatchers.IO) {
        val apiKey = try {
            BuildConfig.GEMINI_API_KEY
        } catch (e: Exception) {
            ""
        }
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            Log.e(TAG, "API Key is missing or default")
            return@withContext null
        }

        val modelSelected = if (useDeepThinking) MODEL_PRO else MODEL_LITE

        val systemPrompt = """
            You are an expert personal productivity AI coordinator. Your job is to analyze the task typed by the user: "$taskInput" and return a perfectly formatted JSON structure with optimized values.
            You must output EXCLUSIVELY valid JSON matching this schema:
            {
               "title": "polished brief title",
               "description": "highly descriptive details with clarity and spacing",
               "priority": "Low" or "Medium" or "High",
               "suggestedDelayHours": integer value of when this should be due relative to now (e.g. 1, 2, 24, 48),
               "pushEnabled": true/false (should we alerts on phone),
               "whatsappEnabled": true/false (whatsapp preference),
               "emailEnabled": true/false (email notification preference),
               "subtasks": ["step 1", "step 2", "step 3"]
            }
            Do not include any greeting or conversational filler. Only output raw JSON starting with { and ending with }.
        """.trimIndent()

        val payload = JSONObject().apply {
            val contents = JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("text", systemPrompt)
                        })
                    })
                })
            }
            put("contents", contents)

            // Configure Generation Parameters
            val generationConfig = JSONObject().apply {
                put("responseMimeType", "application/json")
                if (useDeepThinking) {
                    val thinkingConfig = JSONObject().apply {
                        put("thinkingLevel", "HIGH")
                    }
                    put("thinkingConfig", thinkingConfig)
                }
            }
            put("generationConfig", generationConfig)
        }

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val requestBody = payload.toString().toRequestBody(mediaType)

        val request = Request.Builder()
            .url("$BASE_URL/$modelSelected:generateContent?key=$apiKey")
            .post(requestBody)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.e(TAG, "Failed request: ${response.code} ${response.message}")
                    val bodyStr = response.body?.string() ?: ""
                    Log.e(TAG, "Response: $bodyStr")
                    return@withContext null
                }

                val bodyString = response.body?.string() ?: return@withContext null
                val jsonResponse = JSONObject(bodyString)
                val candidates = jsonResponse.optJSONArray("candidates") ?: return@withContext null
                val candidate = candidates.optJSONObject(0) ?: return@withContext null
                val content = candidate.optJSONObject("content") ?: return@withContext null
                val parts = content.optJSONArray("parts") ?: return@withContext null
                val part = parts.optJSONObject(0) ?: return@withContext null
                val textResponse = part.optString("text") ?: return@withContext null

                // Parse optimized task fields
                val cleanObj = JSONObject(textResponse.trim())
                val subtasksArray = cleanObj.optJSONArray("subtasks")
                val subtaskList = mutableListOf<String>()
                if (subtasksArray != null) {
                    for (i in 0 until subtasksArray.length()) {
                        subtaskList.add(subtasksArray.getString(i))
                    }
                }

                SmartIdea(
                    title = cleanObj.optString("title", taskInput),
                    description = cleanObj.optString("description", ""),
                    priority = cleanObj.optString("priority", "Medium"),
                    suggestedDelayHours = cleanObj.optInt("suggestedDelayHours", 2),
                    pushEnabled = cleanObj.optBoolean("pushEnabled", true),
                    whatsappEnabled = cleanObj.optBoolean("whatsappEnabled", false),
                    emailEnabled = cleanObj.optBoolean("emailEnabled", false),
                    subtasks = subtaskList
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error optimizing task", e)
            null
        }
    }
}
