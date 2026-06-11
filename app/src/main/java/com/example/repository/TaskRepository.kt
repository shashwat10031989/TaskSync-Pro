package com.example.repository

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.model.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class TaskRepository(private val context: Context) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val sharedPrefs: SharedPreferences = context.getSharedPreferences("todo_tasks_prefs", Context.MODE_PRIVATE)
    private val firestorePrefs: SharedPreferences = context.getSharedPreferences("firestore_sync_prefs", Context.MODE_PRIVATE)

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val taskListType = Types.newParameterizedType(List::class.java, Task::class.java)
    private val taskListAdapter = moshi.adapter<List<Task>>(taskListType)

    private val _tasksFlow = MutableStateFlow<List<Task>>(emptyList())
    val tasksFlow: StateFlow<List<Task>> = _tasksFlow.asStateFlow()

    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.OfflineOnly)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private var activeFirestore: FirebaseFirestore? = null
    private val appInstanceName = "FirestoreTodoDynamicApp"

    sealed class SyncStatus {
        object OfflineOnly : SyncStatus()
        object Syncing : SyncStatus()
        data class Synced(val message: String) : SyncStatus()
        data class Error(val error: String) : SyncStatus()
    }

    init {
        // Load offline tasks initially
        loadLocalTasks()
        // Try to connect to Firestore on startup
        tryAutoConnectFirestore()
    }

    private fun loadLocalTasks() {
        val json = sharedPrefs.getString("cached_tasks", null)
        if (!json.isNullOrEmpty()) {
            try {
                _tasksFlow.value = taskListAdapter.fromJson(json) ?: emptyList()
            } catch (e: Exception) {
                Log.e("TaskRepository", "Error deserializing tasks", e)
            }
        }
    }

    private fun saveLocalTasks(tasks: List<Task>) {
        _tasksFlow.value = tasks
        sharedPrefs.edit().putString("cached_tasks", taskListAdapter.toJson(tasks)).apply()
        // Automatically reschedule system alarms and notifications for all loaded active tasks
        com.example.scheduler.TaskNotificationScheduler.rescheduleAllActiveTasks(context, tasks)
    }

    // --- Firebase / Firestore Initialization ---

    fun getSyncCredentials(): Triple<String, String, String> {
        val projectId = firestorePrefs.getString("project_id", "") ?: ""
        val apiKey = firestorePrefs.getString("api_key", "") ?: ""
        val appId = firestorePrefs.getString("app_id", "") ?: ""
        return Triple(projectId, apiKey, appId)
    }

    fun isCloudConfigured(): Boolean {
        val (proj, key, app) = getSyncCredentials()
        return proj.isNotEmpty() && key.isNotEmpty() && app.isNotEmpty()
    }

    private fun tryAutoConnectFirestore() {
        val (proj, key, app) = getSyncCredentials()
        if (proj.isNotEmpty() && key.isNotEmpty() && app.isNotEmpty()) {
            scope.launch {
                setupFirestore(proj, key, app)
            }
        }
    }

    suspend fun setupFirestore(projectId: String, apiKey: String, appId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            _syncStatus.value = SyncStatus.Syncing
            val options = FirebaseOptions.Builder()
                .setProjectId(projectId)
                .setApiKey(apiKey)
                .setApplicationId(appId)
                .build()

            // Safe initialization of separate app instances to prevent conflict with default app
            val firebaseApp = try {
                FirebaseApp.getInstance(appInstanceName)
            } catch (e: Exception) {
                FirebaseApp.initializeApp(context, options, appInstanceName)
            }

            activeFirestore = FirebaseFirestore.getInstance(firebaseApp)
            
            // Save credentials locally
            firestorePrefs.edit()
                .putString("project_id", projectId)
                .putString("api_key", apiKey)
                .putString("app_id", appId)
                .apply()

            _syncStatus.value = SyncStatus.Synced("Cloud Sync connected")
            
            // Fetch latest from Firestore immediately and schedule sync
            pullFromFirestore()
            true
        } catch (e: Exception) {
            Log.e("TaskRepository", "Failed dynamic firestore initialization", e)
            _syncStatus.value = SyncStatus.Error(e.message ?: "Configuration Error")
            false
        }
    }

    fun disconnectFirestore() {
        activeFirestore = null
        firestorePrefs.edit().clear().apply()
        _syncStatus.value = SyncStatus.OfflineOnly
    }

    // --- CRUD Task Operations with Offline-First Sync ---

    fun addTask(task: Task) {
        val current = _tasksFlow.value.toMutableList()
        // Calculate dynamic position (highest + 1.0)
        val maxPos = current.maxOfOrNull { it.position } ?: 0.0
        val withPos = task.copy(position = maxPos + 1.0)
        
        current.add(withPos)
        saveLocalTasks(current)
        triggerPushSync()
    }

    fun updateTask(updated: Task) {
        val current = _tasksFlow.value.map { if (it.id == updated.id) updated else it }
        saveLocalTasks(current)
        triggerPushSync()
    }

    fun deleteTask(taskId: String) {
        val current = _tasksFlow.value.filter { it.id != taskId }
        saveLocalTasks(current)
        
        val firestore = activeFirestore
        if (firestore != null) {
            scope.launch {
                try {
                    _syncStatus.value = SyncStatus.Syncing
                    firestore.collection("tasks").document(taskId).delete().await()
                    _syncStatus.value = SyncStatus.Synced("Task deleted from cloud")
                } catch (e: Exception) {
                    Log.e("TaskRepository", "Delete failed", e)
                    _syncStatus.value = SyncStatus.Error("Delete failed: ${e.localizedMessage}")
                }
            }
        } else {
            triggerPushSync()
        }
    }

    fun deleteTasks(taskIds: List<String>) {
        val current = _tasksFlow.value.filter { it.id !in taskIds }
        saveLocalTasks(current)
        
        val firestore = activeFirestore
        if (firestore != null) {
            scope.launch {
                try {
                    _syncStatus.value = SyncStatus.Syncing
                    val batch = firestore.batch()
                    val tasksCollection = firestore.collection("tasks")
                    taskIds.forEach { taskId ->
                        batch.delete(tasksCollection.document(taskId))
                    }
                    batch.commit().await()
                    _syncStatus.value = SyncStatus.Synced("Multiple tasks deleted from cloud")
                } catch (e: Exception) {
                    Log.e("TaskRepository", "Bulk delete failed", e)
                    _syncStatus.value = SyncStatus.Error("Bulk delete failed: ${e.localizedMessage}")
                }
            }
        } else {
            triggerPushSync()
        }
    }

    fun reorderTasks(newOrder: List<Task>) {
        // Redefined positions based on new client order
        val updatedList = newOrder.mapIndexed { index, task ->
            task.copy(position = index.toDouble() + 1.0)
        }
        saveLocalTasks(updatedList)
        triggerPushSync()
    }

    // --- Bi-directional Cloud Synchronization ---

    fun triggerPushSync() {
        val firestore = activeFirestore ?: return
        scope.launch {
            try {
                _syncStatus.value = SyncStatus.Syncing
                val batch = firestore.batch()
                val tasksCollection = firestore.collection("tasks")
                
                // Firestore write with task list
                _tasksFlow.value.forEach { task ->
                    val docRef = tasksCollection.document(task.id)
                    batch.set(docRef, task.toMap())
                }
                
                batch.commit().await()
                _syncStatus.value = SyncStatus.Synced("Changes pushed to cloud")
            } catch (e: Exception) {
                Log.e("TaskRepository", "Push Sync failed", e)
                _syncStatus.value = SyncStatus.Error("Push failed: ${e.localizedMessage}")
            }
        }
    }

    suspend fun pullFromFirestore(): Boolean = withContext(Dispatchers.IO) {
        val firestore = activeFirestore ?: return@withContext false
        try {
            _syncStatus.value = SyncStatus.Syncing
            val result = firestore.collection("tasks").get().await()
            val tasks = result.map { doc ->
                Task.fromMap(doc.id, doc.data)
            }.sortedBy { it.position }

            if (tasks.isNotEmpty()) {
                saveLocalTasks(tasks)
            }
            _syncStatus.value = SyncStatus.Synced("Successfully synchronized")
            true
        } catch (e: Exception) {
            Log.e("TaskRepository", "Pull Sync failed", e)
            _syncStatus.value = SyncStatus.Error("Pull failed: ${e.localizedMessage}")
            false
        }
    }
}
