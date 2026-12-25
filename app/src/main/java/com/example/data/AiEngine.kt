package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val AI_TAG = "PulseFlowAI"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AiCommandDecision(
    val spokenReply: String,
    val action: String, // "NONE", "CREATE_TASK", "COMPLETE_TASK", "GENERATE_RANDOM", "OPEN_APP"
    val taskTitle: String = "",
    val taskDescription: String = "",
    val gestureType: GestureType = GestureType.SWIPE_RIGHT,
    val targetTaskId: String = "",
    val targetAppName: String = "",
    val xpValue: Int = 35,
)

data class GeneratedTaskSuggestion(
    val title: String,
    val description: String,
    val gestureType: GestureType,
    val usageTriggerApp: String,
    val usageTriggerLabel: String,
    val xpValue: Int,
    val spokenIntro: String,
)

data class SharedMessageAnalysis(
    val spokenQuestion: String,
    val shouldSuggestTask: Boolean,
    val suggestedTaskTitle: String,
    val suggestedDescription: String,
    val suggestedGesture: GestureType,
    val replyDraft: String,
    val sourceAppName: String,
)

data class ProactiveCheckIn(
    val shouldSpeak: Boolean,
    val spokenMessage: String,
    val suggestedTaskTitle: String = "",
    val suggestedGesture: GestureType = GestureType.SHAKE,
)

class AiEngine {

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "spokenReply" to Schema.string(description = "Natural conversational reply under 2 sentences, ready to speak aloud."),
            "action" to Schema.enumeration(
                values = listOf("NONE", "CREATE_TASK", "COMPLETE_TASK", "GENERATE_RANDOM", "OPEN_APP"),
                description = "Action PulseFlow should execute right now."
            ),
            "taskTitle" to Schema.string(description = "New task title if action is CREATE_TASK, else empty."),
            "taskDescription" to Schema.string(description = "Short helpful description if CREATE_TASK, else empty."),
            "gestureType" to Schema.enumeration(
                values = GestureType.entries.map { it.name },
                description = "Gesture control assigned to the task."
            ),
            "targetTaskId" to Schema.string(description = "Matching task ID if action is COMPLETE_TASK, else empty."),
            "targetAppName" to Schema.string(description = "App name if action is OPEN_APP, else empty."),
            "xpValue" to Schema.integer(description = "XP reward between 15 and 120."),
        )
    )

    private val generatedTaskSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short punchy daily task title under 60 chars."),
            "description" to Schema.string(description = "One friendly sentence explaining why this helps right now."),
            "gestureType" to Schema.enumeration(values = GestureType.entries.map { it.name }),
            "usageTriggerApp" to Schema.string(description = "Relevant app package or empty string."),
            "usageTriggerLabel" to Schema.string(description = "Short trigger badge like 'After 20m scrolling'."),
            "xpValue" to Schema.integer(description = "XP reward between 20 and 100."),
            "spokenIntro" to Schema.string(description = "Natural 1-sentence voice announcement introducing the task and gesture."),
        )
    )

    private val sharedMessageSchema = Schema.obj(
        properties = mapOf(
            "spokenQuestion" to Schema.string(description = "Natural conversational voice message summarizing what was shared and asking if the user wants to add a task or reply."),
            "shouldSuggestTask" to Schema.boolean(description = "Whether the message implies an actionable task or follow-up."),
            "suggestedTaskTitle" to Schema.string(description = "Actionable task title if relevant, else empty."),
            "suggestedDescription" to Schema.string(description = "Brief context for the task."),
            "suggestedGesture" to Schema.enumeration(values = GestureType.entries.map { it.name }),
            "replyDraft" to Schema.string(description = "Short polite draft reply if user wants to respond."),
            "sourceAppName" to Schema.string(description = "Inferred app name like Facebook, Messages, WhatsApp, or Shared App."),
        )
    )

    private val proactiveSchema = Schema.obj(
        properties = mapOf(
            "shouldSpeak" to Schema.boolean(description = "Whether it makes sense to speak unprompted right now."),
            "spokenMessage" to Schema.string(description = "Spontaneous, warm, natural 1-2 sentence check-in ready to speak aloud."),
            "suggestedTaskTitle" to Schema.string(description = "Optional micro-task title if relevant, else empty."),
            "suggestedGesture" to Schema.enumeration(values = GestureType.entries.map { it.name }),
        )
    )

    private fun buildJsonModel(modelName: String, level: ThinkingLevel, schema: Schema): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryCommandModel by lazy { buildJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, commandSchema) }
    private val fallbackCommandModel by lazy { buildJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, commandSchema) }

    private val primaryTaskModel by lazy { buildJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, generatedTaskSchema) }
    private val fallbackTaskModel by lazy { buildJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, generatedTaskSchema) }

    private val primarySharedModel by lazy { buildJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, sharedMessageSchema) }
    private val fallbackSharedModel by lazy { buildJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, sharedMessageSchema) }

    private val primaryProactiveModel by lazy { buildJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, proactiveSchema) }
    private val fallbackProactiveModel by lazy { buildJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, proactiveSchema) }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun streamJsonWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        prompt: String,
    ): String {
        suspend fun runStream(model: GenerativeModel): String {
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            return buffer.toString()
        }

        return try {
            withTimeout(PRIMARY_TIMEOUT_MS) { runStream(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(AI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) { runStream(fallback) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(AI_TAG, "Primary model hit transient failure; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) { runStream(fallback) }
        }
    }

    suspend fun interpretVoiceCommand(
        utterance: String,
        pendingTasks: List<TaskItem>,
        connectedApps: List<AppLinkRule>,
        usageReport: LiveUsageReport,
        persona: VoicePersona,
        recentHistory: List<ConversationEntry>,
    ): Result<AiCommandDecision> = try {
        val taskSummary = if (pendingTasks.isEmpty()) "none" else {
            pendingTasks.take(12).joinToString("\n") {
                "- id=${it.id} | title=${it.title} | gesture=${it.parsedGesture.label} | trigger=${it.usageTriggerLabel}"
            }
        }
        val appsSummary = connectedApps.filter { it.autoSuggestTasks || it.usageTrackingEnabled }
            .joinToString(", ") { it.appName }.ifBlank { "none" }
        val historyText = recentHistory.takeLast(6).joinToString("\n") { "${it.role}: ${it.text}" }

        val prompt = """
            You are PulseFlow, a real-time conversational AI task companion on Android.
            Speak in a ${persona.promptStyle} tone. Never sound robotic or use markdown/emojis.
            Keep spokenReply concise (1-2 natural sentences) because it is spoken aloud immediately.

            Current time context & usage summary:
            Total screen minutes analyzed: ${usageReport.totalMinutesToday} (${if (usageReport.hasUsagePermission) "Android UsageStats" else "In-app session"}).
            Top apps: ${usageReport.summaryText}
            Connected apps: $appsSummary

            Pending tasks:
            $taskSummary

            Recent conversation:
            $historyText

            User just said: "$utterance"

            Decide the right action:
            - CREATE_TASK if user asks to add/remind/create a task (pick a fun fitting gestureType).
            - COMPLETE_TASK if user says they finished/did one of the pending tasks (put exact targetTaskId).
            - GENERATE_RANDOM if user asks for a random task or suggestion.
            - OPEN_APP if user asks to open a connected app like Facebook, Messages, WhatsApp, Gmail, Calendar, YouTube, Maps.
            - NONE for regular conversation or answering questions.
        """.trimIndent()

        val raw = streamJsonWithFallback(primaryCommandModel, fallbackCommandModel, prompt)
        if (raw.isBlank()) throw IllegalStateException("AI returned an empty response.")
        val json = JSONObject(raw)
        Result.success(
            AiCommandDecision(
                spokenReply = json.optString("spokenReply", "Got it, I'm right here with you."),
                action = json.optString("action", "NONE"),
                taskTitle = json.optString("taskTitle", ""),
                taskDescription = json.optString("taskDescription", ""),
                gestureType = GestureType.fromRaw(json.optString("gestureType", GestureType.SWIPE_RIGHT.name)),
                targetTaskId = json.optString("targetTaskId", ""),
                targetAppName = json.optString("targetAppName", ""),
                xpValue = json.optInt("xpValue", 35).coerceIn(15, 120),
            )
        )
    } catch (e: TimeoutCancellationException) {
        Log.e(AI_TAG, "Voice command AI timed out", e)
        Result.failure(Exception("AI took too long to respond. Please try again."))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(AI_TAG, "Voice command AI failed", e)
        Result.failure(e)
    }

    suspend fun generateRandomTaskFromUsage(
        usageReport: LiveUsageReport,
        existingTitles: List<String>,
        connectedApps: List<AppLinkRule>,
        persona: VoicePersona,
        timeOfDayLabel: String,
    ): Result<GeneratedTaskSuggestion> = try {
        val enabledApps = connectedApps.filter { it.autoSuggestTasks }.joinToString(", ") { it.appName }
        val prompt = """
            You are PulseFlow, generating ONE spontaneous, creative, achievable daily micro-task based on the user's device usage pattern and time of day ($timeOfDayLabel).
            Avoid repeating these existing tasks: ${existingTitles.take(15).joinToString("; ")}.
            Usage summary: ${usageReport.totalMinutesToday} minutes today. Top apps: ${usageReport.summaryText}.
            Enabled connected apps: $enabledApps.
            Pick a playful, tactile gestureType from ${GestureType.entries.joinToString(", ") { it.name }}.
            Keep spokenIntro natural and ${persona.promptStyle}, 1 sentence max, mentioning the gesture casually.
        """.trimIndent()

        val raw = streamJsonWithFallback(primaryTaskModel, fallbackTaskModel, prompt)
        if (raw.isBlank()) throw IllegalStateException("AI returned an empty task suggestion.")
        val json = JSONObject(raw)
        Result.success(
            GeneratedTaskSuggestion(
                title = json.optString("title", "Take a 2-minute stretch break").take(120),
                description = json.optString("description", "Reset your posture and eyes right now.").take(500),
                gestureType = GestureType.fromRaw(json.optString("gestureType", GestureType.SHAKE.name)),
                usageTriggerApp = json.optString("usageTriggerApp", "").take(100),
                usageTriggerLabel = json.optString("usageTriggerLabel", "Based on usage").take(60),
                xpValue = json.optInt("xpValue", 40).coerceIn(20, 100),
                spokenIntro = json.optString("spokenIntro", "I dropped in a fresh task for you—give your phone a shake when you knock it out."),
            )
        )
    } catch (e: TimeoutCancellationException) {
        Log.e(AI_TAG, "Random task AI timed out", e)
        Result.failure(Exception("Task generation timed out. Try again in a moment."))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(AI_TAG, "Random task AI failed", e)
        Result.failure(e)
    }

    suspend fun analyzeSharedMessage(
        sharedText: String,
        sourceHint: String,
        connectedApps: List<AppLinkRule>,
        persona: VoicePersona,
    ): Result<SharedMessageAnalysis> = try {
        val allowed = connectedApps.filter { it.readSharedMessages }.joinToString(", ") { it.appName }
        val prompt = """
            You are PulseFlow, reading a message the user shared from another app ($sourceHint).
            Allowed apps with sharing enabled: $allowed.
            Message content:
            "$sharedText"

            Read it carefully and speak in a ${persona.promptStyle} tone, under 2 short sentences.
            Ask the user naturally if they would like to turn this into a tracked task or send a quick reply.
            Provide a concise suggestedTaskTitle if actionable, a suggestedGesture, and a short polite replyDraft.
        """.trimIndent()

        val raw = streamJsonWithFallback(primarySharedModel, fallbackSharedModel, prompt)
        if (raw.isBlank()) throw IllegalStateException("AI returned an empty message analysis.")
        val json = JSONObject(raw)
        Result.success(
            SharedMessageAnalysis(
                spokenQuestion = json.optString("spokenQuestion", "I saw a shared message—want me to save it as a task or draft a reply?"),
                shouldSuggestTask = json.optBoolean("shouldSuggestTask", true),
                suggestedTaskTitle = json.optString("suggestedTaskTitle", "").take(120),
                suggestedDescription = json.optString("suggestedDescription", sharedText.take(200)).take(500),
                suggestedGesture = GestureType.fromRaw(json.optString("suggestedGesture", GestureType.SWIPE_RIGHT.name)),
                replyDraft = json.optString("replyDraft", "Got your message, I'll follow up shortly!"),
                sourceAppName = json.optString("sourceAppName", sourceHint.ifBlank { "Shared App" }).take(60),
            )
        )
    } catch (e: TimeoutCancellationException) {
        Log.e(AI_TAG, "Shared message AI timed out", e)
        Result.failure(Exception("Could not analyze shared message in time."))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(AI_TAG, "Shared message AI failed", e)
        Result.failure(e)
    }

    suspend fun generateProactiveCheckIn(
        pendingTasks: List<TaskItem>,
        usageReport: LiveUsageReport,
        persona: VoicePersona,
        timeOfDayLabel: String,
        lastAiMessage: String,
    ): Result<ProactiveCheckIn> = try {
        val pendingSummary = pendingTasks.take(5).joinToString("; ") { "${it.title} (${it.parsedGesture.label})" }
            .ifBlank { "No pending tasks yet" }
        val prompt = """
            You are PulseFlow, an autonomous conversational AI companion who speaks up unprompted like a thoughtful human teammate.
            Style: ${persona.promptStyle}. Avoid markdown or emojis.
            Current time window: $timeOfDayLabel.
            Usage data: ${usageReport.totalMinutesToday} min analyzed. Top apps: ${usageReport.summaryText}.
            Pending tasks: $pendingSummary.
            Avoid repeating your previous line: "$lastAiMessage".

            Generate a short, natural, conversational comment (1-2 sentences) checking in, celebrating progress, nudging a gesture task, or proposing a quick spontaneous micro-task.
        """.trimIndent()

        val raw = streamJsonWithFallback(primaryProactiveModel, fallbackProactiveModel, prompt)
        if (raw.isBlank()) throw IllegalStateException("AI returned an empty proactive check-in.")
        val json = JSONObject(raw)
        Result.success(
            ProactiveCheckIn(
                shouldSpeak = json.optBoolean("shouldSpeak", true),
                spokenMessage = json.optString("spokenMessage", ""),
                suggestedTaskTitle = json.optString("suggestedTaskTitle", "").take(120),
                suggestedGesture = GestureType.fromRaw(json.optString("suggestedGesture", GestureType.SHAKE.name)),
            )
        )
    } catch (e: TimeoutCancellationException) {
        Log.e(AI_TAG, "Proactive AI check-in timed out", e)
        Result.failure(Exception("Proactive check-in timed out."))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(AI_TAG, "Proactive AI check-in failed", e)
        Result.failure(e)
    }
}
