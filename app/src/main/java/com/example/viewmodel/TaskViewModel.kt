package com.example.viewmodel

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.api.GeminiService
import com.example.model.NotificationPreferences
import com.example.model.Task
import com.example.receiver.TaskAlarmReceiver
import com.example.repository.TaskRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

class TaskViewModel(private val context: Context) : ViewModel() {
    private val repository = TaskRepository(context)
    val tasks: StateFlow<List<Task>> = repository.tasksFlow
    val syncStatus: StateFlow<TaskRepository.SyncStatus> = repository.syncStatus

    private val _aiOptimizing = MutableStateFlow(false)
    val aiOptimizing: StateFlow<Boolean> = _aiOptimizing.asStateFlow()

    private val _aiResult = MutableStateFlow<GeminiService.SmartIdea?>(null)
    val aiResult: StateFlow<GeminiService.SmartIdea?> = _aiResult.asStateFlow()

    init {
        // Log setup
        Log.d("TaskViewModel", "TaskViewModel initialized")
    }

    // --- Task CRUD Commands ---

    fun addTask(
        title: String,
        description: String,
        dueDate: Long,
        priority: String,
        pushEnabled: Boolean,
        whatsappEnabled: Boolean,
        emailEnabled: Boolean
    ) {
        val task = Task(
            id = UUID.randomUUID().toString(),
            title = title.ifEmpty { "New Task" },
            description = description,
            dueDate = dueDate,
            priority = priority,
            notificationPreferences = NotificationPreferences(
                pushEnabled = pushEnabled,
                whatsappEnabled = whatsappEnabled,
                emailEnabled = emailEnabled
            ),
            isCompleted = false
        )
        repository.addTask(task)
    }

    fun updateTask(task: Task) {
        repository.updateTask(task)
    }

    fun toggleTaskCompletion(task: Task) {
        val updated = task.copy(isCompleted = !task.isCompleted)
        updateTask(updated)
    }

    fun deleteTask(task: Task) {
        repository.deleteTask(task.id)
        com.example.scheduler.TaskNotificationScheduler.cancelNotificationForTask(context, task)
    }

    fun deleteMultipleTasks(tasksToDelete: List<Task>) {
        repository.deleteTasks(tasksToDelete.map { it.id })
        tasksToDelete.forEach { task ->
            com.example.scheduler.TaskNotificationScheduler.cancelNotificationForTask(context, task)
        }
    }

    fun reorderTasks(newList: List<Task>) {
        repository.reorderTasks(newList)
    }

    // --- Dynamic Firebase Config ---

    fun getSyncCredentials() = repository.getSyncCredentials()
    
    fun isCloudConfigured() = repository.isCloudConfigured()

    fun configureCloudSync(projectId: String, apiKey: String, appId: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            val success = repository.setupFirestore(projectId, apiKey, appId)
            if (success) {
                onSuccess()
            } else {
                onError("Failed to connect with provided keys. Verify Firestore permissions.")
            }
        }
    }

    fun disconnectCloudSync() {
        repository.disconnectFirestore()
    }

    fun triggerPullSync() {
        viewModelScope.launch {
            repository.pullFromFirestore()
        }
    }

    // --- Gemini Smart Task Optimizer ---

    fun optimizeTaskInput(prompt: String, useDeepThinking: Boolean) {
        if (prompt.isBlank()) return
        viewModelScope.launch {
            _aiOptimizing.value = true
            _aiResult.value = null
            try {
                val idea = GeminiService.optimizeTask(prompt, useDeepThinking)
                _aiResult.value = idea
            } catch (e: Exception) {
                Log.e("TaskViewModel", "Failed to optimize via Gemini", e)
            } finally {
                _aiOptimizing.value = false
            }
        }
    }

    fun clearAiResult() {
        _aiResult.value = null
    }
}
