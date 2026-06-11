package com.example.model

import com.google.firebase.firestore.DocumentId

data class NotificationPreferences(
    val pushEnabled: Boolean = true,
    val whatsappEnabled: Boolean = false,
    val emailEnabled: Boolean = false
)

data class Task(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val dueDate: Long = 0L, // epoch milliseconds
    val priority: String = "Medium", // "Low", "Medium", "High"
    val notificationPreferences: NotificationPreferences = NotificationPreferences(),
    val position: Double = 0.0, // Custom position for drag-and-drop reordering
    val isCompleted: Boolean = false
) {
    // For Firestore serialization support without DocumentId dependency if custom mapping is used,
    // or to map firestore documents manually
    fun toMap(): Map<String, Any> {
        return mapOf(
            "id" to id,
            "title" to title,
            "description" to description,
            "dueDate" to dueDate,
            "priority" to priority,
            "isCompleted" to isCompleted,
            "position" to position,
            "notificationPreferences" to mapOf(
                "pushEnabled" to notificationPreferences.pushEnabled,
                "whatsappEnabled" to notificationPreferences.whatsappEnabled,
                "emailEnabled" to notificationPreferences.emailEnabled
            )
        )
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun fromMap(id: String, map: Map<String, Any>): Task {
            val prefsMap = map["notificationPreferences"] as? Map<String, Any>
            val prefs = NotificationPreferences(
                pushEnabled = prefsMap?.get("pushEnabled") as? Boolean ?: true,
                whatsappEnabled = prefsMap?.get("whatsappEnabled") as? Boolean ?: false,
                emailEnabled = prefsMap?.get("emailEnabled") as? Boolean ?: false
            )
            return Task(
                id = id,
                title = map["title"] as? String ?: "",
                description = map["description"] as? String ?: "",
                dueDate = (map["dueDate"] as? Number)?.toLong() ?: 0L,
                priority = map["priority"] as? String ?: "Medium",
                notificationPreferences = prefs,
                position = (map["position"] as? Number)?.toDouble() ?: 0.0,
                isCompleted = map["isCompleted"] as? Boolean ?: false
            )
        }
    }
}
