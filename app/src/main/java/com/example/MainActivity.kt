package com.example

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.api.GeminiService
import com.example.model.Task
import com.example.repository.TaskRepository
import com.example.ui.components.DragAndDropList
import com.example.ui.theme.*
import com.example.viewmodel.TaskViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    containerColor = MaterialTheme.colorScheme.background
                ) { innerPadding ->
                    TodoListApp(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoListApp(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val viewModel = remember { TaskViewModel(context.applicationContext) }

    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val aiOptimizing by viewModel.aiOptimizing.collectAsStateWithLifecycle()
    val aiResult by viewModel.aiResult.collectAsStateWithLifecycle()

    var showAddDialog by remember { mutableStateOf(false) }
    var showSyncSettings by remember { mutableStateOf(false) }
    var showAiAssistant by remember { mutableStateOf(false) }
    var taskToDelete by remember { mutableStateOf<Task?>(null) }
    var isSelectionMode by remember { mutableStateOf(false) }
    val selectedTaskIds = remember { mutableStateListOf<String>() }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }

    // Request necessary runtime permissions for Android 13+
    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val pushGranted = results[Manifest.permission.POST_NOTIFICATIONS] ?: false
        if (!pushGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, "Notification alerts enabled natively in system settings.", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionsLauncher.launch(
                arrayOf(
                    Manifest.permission.POST_NOTIFICATIONS,
                    Manifest.permission.SCHEDULE_EXACT_ALARM
                )
            )
        }
    }

    // Main layouts
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            // Screen Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "TASK WORKSPACE",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonEmerald,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "Drag & drop tasks to set custom sequence",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Multi-select mode trigger
                    IconButton(
                        onClick = {
                            isSelectionMode = !isSelectionMode
                            if (!isSelectionMode) {
                                selectedTaskIds.clear()
                            }
                        },
                        modifier = Modifier
                            .background(if (isSelectionMode) NeonEmerald.copy(alpha = 0.2f) else SlateCardHeader, CircleShape)
                            .size(44.dp)
                            .testTag("multi_select_mode_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Checklist,
                            contentDescription = "Multi-select mode",
                            tint = if (isSelectionMode) NeonEmerald else TextSecondary
                        )
                    }

                    // AI Assistant Trigger
                    IconButton(
                        onClick = { showAiAssistant = true },
                        modifier = Modifier
                            .background(SlateCardHeader, CircleShape)
                            .size(44.dp)
                            .testTag("ai_assistant_nav_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "AI Assistant",
                            tint = SkyBlue
                        )
                    }

                    // Sync Indicator Settings
                    IconButton(
                        onClick = { showSyncSettings = true },
                        modifier = Modifier
                            .background(SlateCardHeader, CircleShape)
                            .size(44.dp)
                            .testTag("cloud_settings_nav_button")
                    ) {
                        val iconColor = when (syncStatus) {
                            is TaskRepository.SyncStatus.Synced -> NeonEmerald
                            is TaskRepository.SyncStatus.Syncing -> SkyBlue
                            is TaskRepository.SyncStatus.Error -> PriorityHigh
                            else -> TextSecondary
                        }
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = "Sync settings",
                            tint = iconColor
                        )
                    }
                }
            }

            // Sync Status Mini Info Bar
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateCardHeader),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .clickable { showSyncSettings = true }
                    .testTag("cloud_status_banner")
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val statusLabel = when (val s = syncStatus) {
                        is TaskRepository.SyncStatus.Synced -> s.message
                        is TaskRepository.SyncStatus.Syncing -> "Cloud synchronization in progress..."
                        is TaskRepository.SyncStatus.Error -> "Sync Error: ${s.error}"
                        else -> "Offline-Only mode (Tap to link Firestore)"
                    }
                    val statusColor = when (syncStatus) {
                        is TaskRepository.SyncStatus.Synced -> NeonEmerald
                        is TaskRepository.SyncStatus.Syncing -> SkyBlue
                        is TaskRepository.SyncStatus.Error -> PriorityHigh
                        else -> TextSecondary
                    }

                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(statusColor, CircleShape)
                    )
                    Text(
                        text = statusLabel,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "settings icon",
                        tint = TextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Stats Crescent Section
            TaskMetricsHeader(tasks = tasks)

            Spacer(modifier = Modifier.height(12.dp))

            AnimatedVisibility(
                visible = isSelectionMode,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SlateCardHeader),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .testTag("multi_select_control_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    isSelectionMode = false
                                    selectedTaskIds.clear()
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Exit selection mode", tint = TextPrimary, modifier = Modifier.size(20.dp))
                            }
                            Text(
                                text = "${selectedTaskIds.size} Selected",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextButton(
                                onClick = {
                                    if (selectedTaskIds.size == tasks.size) {
                                        selectedTaskIds.clear()
                                    } else {
                                        selectedTaskIds.clear()
                                        selectedTaskIds.addAll(tasks.map { it.id })
                                    }
                                },
                                modifier = Modifier.testTag("select_all_toggle_button")
                            ) {
                                Text(
                                    text = if (selectedTaskIds.size == tasks.size) "Clear" else "Select All",
                                    color = NeonEmerald,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Button(
                                onClick = { showBulkDeleteConfirm = true },
                                enabled = selectedTaskIds.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PriorityHigh,
                                    contentColor = Color.White,
                                    disabledContainerColor = SlateCard,
                                    disabledContentColor = TextMuted
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("bulk_delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Bulk delete icon",
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Delete", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Task list body
            if (tasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.List,
                            contentDescription = "Empty",
                            tint = TextMuted,
                            modifier = Modifier.size(64.dp)
                        )
                        Text(
                            text = "No tasks listed",
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary
                        )
                        Text(
                            text = "Tap + to add or use AI Smart Assistant!",
                            fontSize = 12.sp,
                            color = TextMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                DragAndDropList(
                    items = tasks,
                    onMove = { from, to ->
                        val listMutable = tasks.toMutableList()
                        val item = listMutable.removeAt(from)
                        listMutable.add(to, item)
                        viewModel.reorderTasks(listMutable)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("task_drag_and_drop_list")
                ) { task, isDragging ->
                    TaskRowItem(
                        task = task,
                        isSelectionMode = isSelectionMode,
                        isSelected = selectedTaskIds.contains(task.id),
                        onSelectedChange = { selected ->
                            if (selected) {
                                selectedTaskIds.add(task.id)
                            } else {
                                selectedTaskIds.remove(task.id)
                            }
                        },
                        onCompletedToggle = { viewModel.toggleTaskCompletion(task) },
                        onDelete = { taskToDelete = task }
                    )
                }
            }
        }

        // Floating Action Button
        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = NeonEmerald,
            contentColor = Color.Black,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
                .size(60.dp)
                .testTag("add_task_fab")
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add Task", modifier = Modifier.size(28.dp))
        }

        // Dialogs and sheets
        if (showAddDialog) {
            TaskFormDialog(
                viewModel = viewModel,
                aiResult = aiResult,
                onDismiss = {
                    showAddDialog = false
                    viewModel.clearAiResult()
                },
                onTaskCreated = { title, desc, due, priority, push, wa, mail ->
                    viewModel.addTask(title, desc, due, priority, push, wa, mail)
                    showAddDialog = false
                    viewModel.clearAiResult()
                }
            )
        }

        if (showSyncSettings) {
            SyncSettingsDialog(
                viewModel = viewModel,
                onDismiss = { showSyncSettings = false }
            )
        }

        if (showAiAssistant) {
            AiAssistantDialog(
                viewModel = viewModel,
                aiOptimizing = aiOptimizing,
                aiResult = aiResult,
                onDismiss = { showAiAssistant = false },
                onAdoptTask = {
                    showAiAssistant = false
                    showAddDialog = true // Propagates optimization directly to the dialog form
                }
            )
        }

        if (taskToDelete != null) {
            DeleteConfirmationDialog(
                task = taskToDelete!!,
                onConfirm = {
                    viewModel.deleteTask(taskToDelete!!)
                    taskToDelete = null
                },
                onDismiss = {
                    taskToDelete = null
                }
            )
        }

        if (showBulkDeleteConfirm) {
            BulkDeleteConfirmationDialog(
                count = selectedTaskIds.size,
                onConfirm = {
                    val tasksToDelete = tasks.filter { selectedTaskIds.contains(it.id) }
                    viewModel.deleteMultipleTasks(tasksToDelete)
                    selectedTaskIds.clear()
                    isSelectionMode = false
                    showBulkDeleteConfirm = false
                },
                onDismiss = {
                    showBulkDeleteConfirm = false
                }
            )
        }
    }
}

// Stats metrics
@Composable
fun TaskMetricsHeader(tasks: List<Task>) {
    val total = tasks.size
    val completed = tasks.count { it.isCompleted }
    val progress = if (total > 0) completed.toFloat() / total else 0f
    val pending = total - completed

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateCard),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Daily Sprint Progress",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text(
                    text = "$completed of $total Tasks completed",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Column {
                        Text("PENDING", fontSize = 9.sp, color = TextSecondary, fontWeight = FontWeight.Bold)
                        Text("$pending", fontSize = 16.sp, color = SkyBlue, fontWeight = FontWeight.Bold)
                    }
                    Column {
                        Text("COMPLETED", fontSize = 9.sp, color = TextSecondary, fontWeight = FontWeight.Bold)
                        Text("$completed", fontSize = 16.sp, color = NeonEmerald, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(60.dp)
            ) {
                CircularProgressIndicator(
                    progress = progress,
                    modifier = Modifier.fillMaxSize(),
                    color = NeonEmerald,
                    strokeWidth = 6.dp,
                    trackColor = SlateCardHeader
                )
                Text(
                    text = "${(progress * 100).toInt()}%",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
        }
    }
}

// Single task list item
@Composable
fun TaskRowItem(
    task: Task,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onSelectedChange: (Boolean) -> Unit,
    onCompletedToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val priorityColor = when (task.priority) {
        "High" -> PriorityHigh
        "Medium" -> PriorityMedium
        else -> PriorityLow
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) SlateCardHeader else SlateCard
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("task_item_card_${task.id}")
            .clickable {
                if (isSelectionMode) {
                    onSelectedChange(!isSelected)
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isSelectionMode) {
                // Multi-select checkbox
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onSelectedChange(it) },
                    colors = CheckboxDefaults.colors(
                        checkedColor = NeonEmerald,
                        uncheckedColor = TextMuted,
                        checkmarkColor = Color.Black
                    ),
                    modifier = Modifier.testTag("task_checkbox_${task.id}")
                )
            } else {
                // Drag Grip handle
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "Drag Grip handle",
                    tint = TextMuted,
                    modifier = Modifier
                        .size(24.dp)
                        .padding(end = 4.dp)
                )

                // Custom Styled Circular Checkbox
                IconButton(
                    onClick = onCompletedToggle,
                    modifier = Modifier.size(28.dp)
                ) {
                    if (task.isCompleted) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Toggle Complete",
                            tint = NeonEmerald,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .border(2.dp, TextMuted, CircleShape)
                                .background(Color.Transparent, CircleShape)
                        )
                    }
                }
            }

            // Task Texts details
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = task.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (task.isCompleted) TextSecondary else TextPrimary,
                    textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                )
                if (task.description.isNotEmpty()) {
                    Text(
                        text = task.description,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        maxLines = 2,
                        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    )
                }

                // Metadata details
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Priority tag
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(priorityColor.copy(alpha = 0.15f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(tasksLabel(task.priority), fontSize = 9.sp, color = priorityColor, fontWeight = FontWeight.Bold)
                    }

                    // Due date if active
                    if (task.dueDate > 0) {
                        val formatted = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(task.dueDate))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.AccessTime, contentDescription = "Alarm date", tint = TextMuted, modifier = Modifier.size(12.dp))
                            Text(formatted, fontSize = 10.sp, color = TextSecondary)
                        }
                    }

                    // Reminder Preference indicator lights
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (task.notificationPreferences.pushEnabled) {
                            Icon(Icons.Outlined.Notifications, contentDescription = "Push Alerts enabled", tint = SkyBlue, modifier = Modifier.size(12.dp))
                        }
                        if (task.notificationPreferences.whatsappEnabled) {
                            Icon(Icons.Default.Message, contentDescription = "WhatsApp Reminders enabled", tint = NeonEmerald, modifier = Modifier.size(12.dp))
                        }
                        if (task.notificationPreferences.emailEnabled) {
                            Icon(Icons.Outlined.Email, contentDescription = "Email Alerts enabled", tint = SkyBlue, modifier = Modifier.size(12.dp))
                        }
                    }
                }
            }

            if (!isSelectionMode) {
                // Trash delete button
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete Task",
                        tint = PriorityHigh.copy(alpha = 0.8f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

// Convert low/medium/high to label
private fun tasksLabel(p: String): String {
    return p.uppercase(Locale.getDefault())
}

// Form Creation & Adoption Sheet Dialog
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskFormDialog(
    viewModel: TaskViewModel,
    aiResult: GeminiService.SmartIdea?,
    onDismiss: () -> Unit,
    onTaskCreated: (String, String, Long, String, Boolean, Boolean, Boolean) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("Medium") }
    
    // Notification parameters
    var pushEnabled by remember { mutableStateOf(true) }
    var whatsappEnabled by remember { mutableStateOf(false) }
    var emailEnabled by remember { mutableStateOf(false) }

    // Date calculations
    var delayValueHours by remember { mutableStateOf("4") }

    // Adopt AI proposal if exists
    LaunchedEffect(aiResult) {
        if (aiResult != null) {
            title = aiResult.title
            description = aiResult.description
            priority = aiResult.priority
            pushEnabled = aiResult.pushEnabled
            whatsappEnabled = aiResult.whatsappEnabled
            emailEnabled = aiResult.emailEnabled
            delayValueHours = aiResult.suggestedDelayHours.toString()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Task, contentDescription = "create", tint = NeonEmerald)
                Text("Design New Task", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        },
        containerColor = SlateCard,
        tonalElevation = 6.dp,
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task Title", color = TextSecondary) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonEmerald,
                        unfocusedBorderColor = SlateCardHeader,
                        focusedLabelColor = NeonEmerald,
                        unfocusedLabelColor = TextSecondary,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_title_input")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Task Description / Checklist", color = TextSecondary) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonEmerald,
                        unfocusedBorderColor = SlateCardHeader,
                        focusedLabelColor = NeonEmerald,
                        unfocusedLabelColor = TextSecondary,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // AI Inline quick filler indicator
                if (aiResult != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SlateCardHeader),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("✨ AI SMART ENHANCEMENT APPLIED", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SkyBlue)
                            if (aiResult.subtasks.isNotEmpty()) {
                                Text("Suggested Milestones/Subtasks:", fontSize = 10.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                for (subtask in aiResult.subtasks) {
                                    Text("• $subtask", fontSize = 10.sp, color = TextSecondary)
                                }
                            }
                        }
                    }
                }

                // Priority Row Selection
                Text("Task Priority", fontSize = 12.sp, color = TextSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Low", "Medium", "High").forEach { level ->
                        val selected = priority == level
                        val levelColor = when (level) {
                            "High" -> PriorityHigh
                            "Medium" -> PriorityMedium
                            else -> PriorityLow
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) levelColor.copy(alpha = 0.2f) else SlateCardHeader)
                                .clickable { priority = level }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = level,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) levelColor else TextSecondary
                            )
                        }
                    }
                }

                // Reminder Timer selection (Hours in future)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = delayValueHours,
                        onValueChange = { if (it.all { char -> char.isDigit() }) delayValueHours = it },
                        label = { Text("Reminder Delay (Hours)", color = TextSecondary) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = NeonEmerald,
                            unfocusedBorderColor = SlateCardHeader,
                            focusedLabelColor = NeonEmerald
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Reminders Customized Alert checkbox
                Text("Notification Reminder Delivery channels", fontSize = 12.sp, color = TextSecondary)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = pushEnabled,
                            onCheckedChange = { pushEnabled = it },
                            colors = CheckboxDefaults.colors(checkedColor = NeonEmerald, uncheckedColor = TextMuted)
                        )
                        Text("Mobile Push Notification Alert", fontSize = 13.sp, color = TextPrimary)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = whatsappEnabled,
                            onCheckedChange = { whatsappEnabled = it },
                            colors = CheckboxDefaults.colors(checkedColor = NeonEmerald, uncheckedColor = TextMuted)
                        )
                        Icon(Icons.Default.Message, contentDescription = "whatsapp", tint = NeonEmerald, modifier = Modifier.size(16.dp).padding(horizontal = 2.dp))
                        Text("WhatsApp Reminder Hook Payload", fontSize = 13.sp, color = TextPrimary)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = emailEnabled,
                            onCheckedChange = { emailEnabled = it },
                            colors = CheckboxDefaults.colors(checkedColor = NeonEmerald, uncheckedColor = TextMuted)
                        )
                        Icon(Icons.Outlined.Email, contentDescription = "email", tint = SkyBlue, modifier = Modifier.size(16.dp).padding(horizontal = 2.dp))
                        Text("Email Reminder Dispatch Gateway", fontSize = 13.sp, color = TextPrimary)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val actualDelayMs = (delayValueHours.toLongOrNull() ?: 1L) * 3600 * 1000
                    val targetEpoch = System.currentTimeMillis() + actualDelayMs
                    onTaskCreated(
                        title,
                        description,
                        targetEpoch,
                        priority,
                        pushEnabled,
                        whatsappEnabled,
                        emailEnabled
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonEmerald, contentColor = Color.Black),
                modifier = Modifier.testTag("submit_task_button")
            ) {
                Text("Schedule Task", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

// Dialog for dynamic Firestore Linking Settings
@Composable
fun SyncSettingsDialog(
    viewModel: TaskViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val credentialsAndSettings = remember { viewModel.getSyncCredentials() }

    var projectId by remember { mutableStateOf(credentialsAndSettings.first) }
    var apiKey by remember { mutableStateOf(credentialsAndSettings.second) }
    var appId by remember { mutableStateOf(credentialsAndSettings.third) }

    var statusMessage by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Sync, contentDescription = "Sync", tint = SkyBlue)
                Text("Cloud Synchronization Settings", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            }
        },
        containerColor = SlateCard,
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Sync with Google Cloud Firestore. Enter your credentials to initialize synchronization.",
                    fontSize = 11.sp,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = projectId,
                    onValueChange = { projectId = it },
                    label = { Text("Firestore Project ID", color = TextSecondary) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = SkyBlue,
                        unfocusedBorderColor = SlateCardHeader,
                        focusedLabelColor = SkyBlue
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Firebase API Key", color = TextSecondary) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = SkyBlue,
                        unfocusedBorderColor = SlateCardHeader,
                        focusedLabelColor = SkyBlue
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = appId,
                    onValueChange = { appId = it },
                    label = { Text("Firebase Application ID", color = TextSecondary) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = SkyBlue,
                        unfocusedBorderColor = SlateCardHeader,
                        focusedLabelColor = SkyBlue
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (statusMessage.isNotEmpty()) {
                    Text(text = statusMessage, fontSize = 11.sp, color = PriorityHigh, fontWeight = FontWeight.SemiBold)
                }

                if (viewModel.isCloudConfigured()) {
                    Button(
                        onClick = {
                            viewModel.disconnectCloudSync()
                            projectId = ""
                            apiKey = ""
                            appId = ""
                            statusMessage = "Cloud Sync disconnected."
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PriorityHigh.copy(alpha = 0.2f), contentColor = PriorityHigh),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Disconnect Firestore Cloud")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (projectId.isEmpty() || apiKey.isEmpty() || appId.isEmpty()) {
                        statusMessage = "Please complete all Firestore linkage fields."
                        return@Button
                    }
                    isSaving = true
                    viewModel.configureCloudSync(
                        projectId = projectId,
                        apiKey = apiKey,
                        appId = appId,
                        onSuccess = {
                            isSaving = false
                            Toast.makeText(context, "Cloud sync configured. Fetching tasks...", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        },
                        onError = { err ->
                            isSaving = false
                            statusMessage = err
                        }
                    )
                },
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(containerColor = SkyBlue, contentColor = Color.Black)
            ) {
                Text(if (isSaving) "Connecting..." else "Link Firestore", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = TextSecondary)
            }
        }
    )
}

// Dialog for Gemini Smart Assistant raw task planning
@Composable
fun AiAssistantDialog(
    viewModel: TaskViewModel,
    aiOptimizing: Boolean,
    aiResult: GeminiService.SmartIdea?,
    onDismiss: () -> Unit,
    onAdoptTask: () -> Unit
) {
    var rawInput by remember { mutableStateOf("") }
    var deepThinkingChecked by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, contentDescription = "AI", tint = SkyBlue)
                Text("Gemini Smart Task Brain", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            }
        },
        containerColor = SlateCard,
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Type any raw thought. Gemini will design custom due dates, descriptive guides, prioritize steps, and pick notification channels.",
                    fontSize = 11.sp,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = rawInput,
                    onValueChange = { rawInput = it },
                    placeholder = { Text("e.g. Clean the garage tomorrow morning and trigger push and whatsapp reminders", color = TextMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = SkyBlue,
                        unfocusedBorderColor = SlateCardHeader,
                        focusedLabelColor = SkyBlue
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Enable High Deep Thinking", fontSize = 12.sp, color = TextSecondary)
                    Switch(
                        checked = deepThinkingChecked,
                        onCheckedChange = { deepThinkingChecked = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = SkyBlue, checkedTrackColor = SkyBlue.copy(alpha = 0.3f))
                    )
                }

                if (aiOptimizing) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(color = SkyBlue, modifier = Modifier.size(24.dp))
                        Text("Gemini is formulating task plan...", fontSize = 12.sp, color = SkyBlue)
                    }
                }

                AnimatedVisibility(
                    visible = aiResult != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    if (aiResult != null) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SlateCardHeader),
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("✨ SUGGESTED OPTIMIZED LAYOUT", fontSize = 10.sp, color = SkyBlue, fontWeight = FontWeight.Bold)
                                Text("Title: ${aiResult.title}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text("Notes: ${aiResult.description}", fontSize = 11.sp, color = TextSecondary)
                                Text("Priority: ${aiResult.priority}", fontSize = 11.sp, color = NeonEmerald)
                                Text("Deliveries: " + buildString {
                                    if (aiResult.pushEnabled) append("Push📱 ")
                                    if (aiResult.whatsappEnabled) append("WhatsApp🟢 ")
                                    if (aiResult.emailEnabled) append("Email📧 ")
                                }, fontSize = 11.sp, color = TextSecondary)

                                if (aiResult.subtasks.isNotEmpty()) {
                                    Divider(color = SlateCard, modifier = Modifier.padding(vertical = 4.dp))
                                    Text("Suggested Milestones:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    for (subtask in aiResult.subtasks) {
                                        Text("• $subtask", fontSize = 10.sp, color = TextSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (aiResult != null) {
                Button(
                    onClick = onAdoptTask,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonEmerald, contentColor = Color.Black)
                ) {
                    Text("Adopt AI Layout", fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = { viewModel.optimizeTaskInput(rawInput, deepThinkingChecked) },
                    enabled = !aiOptimizing && rawInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = SkyBlue, contentColor = Color.Black)
                ) {
                    Text("Query Gemini", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = TextSecondary)
            }
        }
    )
}

@Composable
fun DeleteConfirmationDialog(
    task: Task,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = "Warning",
                    tint = PriorityHigh
                )
                Text(
                    text = "Confirm Deletion",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
        },
        containerColor = SlateCard,
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Are you sure you want to permanently delete this task? This action cannot be undone.",
                    fontSize = 14.sp,
                    color = TextSecondary
                )
                Card(
                    colors = CardDefaults.cardColors(containerColor = SlateCardHeader),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = task.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        if (task.description.isNotBlank()) {
                            Text(
                                text = task.description,
                                fontSize = 12.sp,
                                color = TextSecondary,
                                maxLines = 3
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PriorityHigh,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("confirm_delete_button")
            ) {
                Text("Delete", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_delete_button")
            ) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
fun BulkDeleteConfirmationDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = "Warning",
                    tint = PriorityHigh
                )
                Text(
                    text = "Confirm Bulk Deletion",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
        },
        containerColor = SlateCard,
        text = {
            Text(
                text = "Are you sure you want to permanently delete all $count selected tasks? This action cannot be undone and will delete them from Firestore if connected to Cloud Synchronization.",
                fontSize = 14.sp,
                color = TextSecondary
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PriorityHigh,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("confirm_bulk_delete_button")
            ) {
                Text("Delete $count Tasks", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_bulk_delete_button")
            ) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}
