package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class TaskStatus(val label: String) {
    PENDING("Pending"),
    COMPLETED("Completed"),
    SKIPPED("Skipped");

    companion object {
        fun fromRaw(raw: String?): TaskStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class TaskOrigin(val label: String) {
    MANUAL("Manual"),
    AI_USAGE("AI Usage"),
    SHARED_APP("Shared App"),
    VOICE("Voice");

    companion object {
        fun fromRaw(raw: String?): TaskOrigin =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

enum class GestureType(val label: String, val cue: String) {
    SWIPE_RIGHT("Swipe Right", "Swipe card right"),
    DOUBLE_TAP("Double Tap", "Double-tap card"),
    SHAKE("Shake", "Shake your phone"),
    TILT_LEFT("Tilt Left", "Tilt device left"),
    LONG_PRESS("Long Press", "Press and hold");

    companion object {
        fun fromRaw(raw: String?): GestureType =
            entries.firstOrNull { it.name == raw } ?: SWIPE_RIGHT

        fun random(): GestureType = entries.random()
    }
}

enum class CompletionSource(val label: String) {
    NONE("Not completed"),
    GESTURE("Gesture"),
    USAGE_AUTO("Usage Detected"),
    VOICE("Voice Command"),
    TAP("Tap");

    companion object {
        fun fromRaw(raw: String?): CompletionSource =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class AppCategory(val label: String) {
    MESSAGING("Messaging"),
    SOCIAL("Social"),
    PRODUCTIVITY("Productivity"),
    MEDIA("Media"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): AppCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class ConversationRole {
    USER,
    AI,
    PROACTIVE,
    SHARED;

    companion object {
        fun fromRaw(raw: String?): ConversationRole =
            entries.firstOrNull { it.name == raw } ?: AI
    }
}

enum class VoicePersona(val label: String, val pitch: Float, val rateMultiplier: Float, val promptStyle: String) {
    WARM("Warm", 1.02f, 0.96f, "warm, empathetic, relaxed, like a thoughtful friend"),
    ENERGETIC("Energetic", 1.09f, 1.06f, "upbeat, playful, encouraging, crisp"),
    CALM("Calm", 0.92f, 0.88f, "soothing, unhurried, grounded, minimal");

    companion object {
        fun fromRaw(raw: String?): VoicePersona =
            entries.firstOrNull { it.name == raw } ?: WARM
    }
}

enum class UsageSource {
    USAGE_STATS,
    IN_APP_ACTIVITY;

    companion object {
        fun fromRaw(raw: String?): UsageSource =
            entries.firstOrNull { it.name == raw } ?: IN_APP_ACTIVITY
    }
}

@Keep
@IgnoreExtraProperties
data class TaskItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val description: String = "",
    val status: String = TaskStatus.PENDING.name,
    val origin: String = TaskOrigin.MANUAL.name,
    val gestureType: String = GestureType.SWIPE_RIGHT.name,
    val usageTriggerApp: String = "",
    val usageTriggerLabel: String = "",
    val sourceAppName: String = "",
    val linkedMessageSnippet: String = "",
    val xpValue: Int = 25,
    val completedBy: String = CompletionSource.NONE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: TaskStatus get() = TaskStatus.fromRaw(status)
    val parsedOrigin: TaskOrigin get() = TaskOrigin.fromRaw(origin)
    val parsedGesture: GestureType get() = GestureType.fromRaw(gestureType)
    val parsedCompletedBy: CompletionSource get() = CompletionSource.fromRaw(completedBy)
}

@Keep
@IgnoreExtraProperties
data class AppLinkRule(
    @DocumentId val id: String = "",
    val userId: String = "",
    val appName: String = "",
    val packageName: String = "",
    val category: String = AppCategory.OTHER.name,
    val autoSuggestTasks: Boolean = true,
    val readSharedMessages: Boolean = true,
    val usageTrackingEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedCategory: AppCategory get() = AppCategory.fromRaw(category)
}

@Keep
@IgnoreExtraProperties
data class ConversationEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = ConversationRole.AI.name,
    val text: String = "",
    val suggestedTaskTitle: String = "",
    val sourceApp: String = "",
    val spoken: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val parsedRole: ConversationRole get() = ConversationRole.fromRaw(role)
}

@Keep
@IgnoreExtraProperties
data class UserPreferences(
    @DocumentId val id: String = "prefs",
    val userId: String = "",
    val proactiveVoiceEnabled: Boolean = true,
    val handsFreeListenEnabled: Boolean = false,
    val proactiveIntervalSec: Int = 90,
    val autoUsageAnalysisEnabled: Boolean = true,
    val voicePersona: String = VoicePersona.WARM.name,
    val speechRate: Double = 1.0,
    val gestureSensitivity: Double = 1.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedPersona: VoicePersona get() = VoicePersona.fromRaw(voicePersona)
}

@Keep
@IgnoreExtraProperties
data class UsageSnapshot(
    @DocumentId val id: String = "",
    val userId: String = "",
    val totalMinutesToday: Int = 0,
    val topAppsSummary: String = "",
    val source: String = UsageSource.IN_APP_ACTIVITY.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val parsedSource: UsageSource get() = UsageSource.fromRaw(source)
}

data class AppUsageEntry(
    val packageName: String,
    val appName: String,
    val minutesToday: Int,
)

data class LiveUsageReport(
    val hasUsagePermission: Boolean,
    val totalMinutesToday: Int,
    val topApps: List<AppUsageEntry>,
    val summaryText: String,
)

sealed interface UiDataState<out T> {
    data object Loading : UiDataState<Nothing>
    data class Success<T>(val data: T) : UiDataState<T>
    data class Error(val message: String) : UiDataState<Nothing>
}

enum class AiOrbMode {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
}
