package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiEngine
import com.example.data.AiOrbMode
import com.example.data.AppCategory
import com.example.data.AppLinkRule
import com.example.data.CompletionSource
import com.example.data.ConversationEntry
import com.example.data.ConversationRole
import com.example.data.GestureType
import com.example.data.LiveUsageReport
import com.example.data.PulseFlowRepository
import com.example.data.SharedMessageAnalysis
import com.example.data.TaskItem
import com.example.data.TaskOrigin
import com.example.data.TaskStatus
import com.example.data.UiDataState
import com.example.data.UserPreferences
import com.example.data.VoicePersona
import com.example.device.GestureSensorEngine
import com.example.device.InterceptedMessage
import com.example.device.NotificationBridge
import com.example.device.UsageStatsHelper
import com.example.device.VoiceEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val VM_TAG = "PulseFlowVM"

data class PendingSharedPrompt(
    val rawText: String,
    val sourceAppName: String,
    val analysis: SharedMessageAnalysis?,
    val isAnalyzing: Boolean,
    val interceptedMessage: InterceptedMessage? = null,
)

class PulseFlowViewModel(
    private val app: Application,
    private val uid: String,
    private val repository: PulseFlowRepository,
    private val aiEngine: AiEngine,
) : ViewModel() {

    val voiceEngine = VoiceEngine(app)
    val gestureEngine = GestureSensorEngine(app)

    private val sessionStartMs = System.currentTimeMillis()
    private var proactiveJob: Job? = null
    private var hasGreeted = false

    val tasksState: StateFlow<UiDataState<List<TaskItem>>> = repository.observeTasks(uid)
        .map<List<TaskItem>, UiDataState<List<TaskItem>>> { UiDataState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(UiDataState.Error((fsErr ?: error).message ?: "Failed to load tasks."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiDataState.Loading)

    val appLinksState: StateFlow<UiDataState<List<AppLinkRule>>> = repository.observeAppLinks(uid)
        .map<List<AppLinkRule>, UiDataState<List<AppLinkRule>>> { UiDataState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(UiDataState.Error((fsErr ?: error).message ?: "Failed to load connected apps."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiDataState.Loading)

    val conversationState: StateFlow<UiDataState<List<ConversationEntry>>> = repository.observeConversations(uid)
        .map<List<ConversationEntry>, UiDataState<List<ConversationEntry>>> { UiDataState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(UiDataState.Error((fsErr ?: error).message ?: "Failed to load conversations."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiDataState.Loading)

    val preferences: StateFlow<UserPreferences> = repository.observePreferences(uid)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.e(VM_TAG, "Preferences stream error", fsErr ?: error)
            emit(UserPreferences(userId = uid))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserPreferences(userId = uid))

    private val _usageReport = MutableStateFlow(
        UsageStatsHelper.readUsageReport(app, emptyList(), sessionStartMs)
    )
    val usageReport: StateFlow<LiveUsageReport> = _usageReport.asStateFlow()

    private val _aiThinking = MutableStateFlow(false)
    val aiThinking: StateFlow<Boolean> = _aiThinking.asStateFlow()

    private val _aiError = MutableStateFlow<String?>(null)
    val aiError: StateFlow<String?> = _aiError.asStateFlow()

    private val _pendingSharedPrompt = MutableStateFlow<PendingSharedPrompt?>(null)
    val pendingSharedPrompt: StateFlow<PendingSharedPrompt?> = _pendingSharedPrompt.asStateFlow()

    private val _lastGestureBanner = MutableStateFlow<String?>(null)
    val lastGestureBanner: StateFlow<String?> = _lastGestureBanner.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _hasNotificationAccess = MutableStateFlow(
        NotificationBridge.isNotificationAccessGranted(app)
    )
    val hasNotificationAccess: StateFlow<Boolean> = _hasNotificationAccess.asStateFlow()

    val interceptedCount: StateFlow<Int> = NotificationBridge.interceptedCount

    val orbMode: StateFlow<AiOrbMode> = _aiThinking
        .map { thinking ->
            when {
                thinking -> AiOrbMode.THINKING
                voiceEngine.isSpeaking.value -> AiOrbMode.SPEAKING
                voiceEngine.isListening.value -> AiOrbMode.LISTENING
                else -> AiOrbMode.IDLE
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AiOrbMode.IDLE)

    init {
        viewModelScope.launch {
            repository.ensureDefaultsInitialized(uid)
            refreshUsageAnalysis(syncToCloud = false)
        }
        observeVoiceTranscripts()
        observeHardwareGestures()
        observePreferencesSideEffects()
        observeConnectedAppSync()
        observeIncomingNotifications()
        scheduleGreetingCheck()
    }

    private fun currentTasks(): List<TaskItem> =
        (tasksState.value as? UiDataState.Success)?.data.orEmpty()

    private fun currentApps(): List<AppLinkRule> =
        (appLinksState.value as? UiDataState.Success)?.data.orEmpty()

    private fun currentHistory(): List<ConversationEntry> =
        (conversationState.value as? UiDataState.Success)?.data.orEmpty()

    private fun observeVoiceTranscripts() {
        viewModelScope.launch {
            voiceEngine.finalTranscripts.collect { utterance ->
                sendUserMessage(utterance, fromVoice = true)
            }
        }
    }

    private fun observeHardwareGestures() {
        viewModelScope.launch {
            gestureEngine.detectedGesture.collect { gesture ->
                val matchingTask = currentTasks().firstOrNull {
                    it.parsedStatus == TaskStatus.PENDING && it.parsedGesture == gesture
                } ?: currentTasks().firstOrNull { it.parsedStatus == TaskStatus.PENDING }
                if (matchingTask != null) {
                    completeTask(matchingTask, CompletionSource.GESTURE)
                    val msg = "${gesture.label} detected — completed \"${matchingTask.title}\""
                    _lastGestureBanner.value = msg
                    voiceEngine.speak("Nice ${gesture.label.lowercase()}! I checked off ${matchingTask.title}.")
                    launch {
                        delay(4000L)
                        if (_lastGestureBanner.value == msg) _lastGestureBanner.value = null
                    }
                } else {
                    _lastGestureBanner.value = "${gesture.label} detected — generating a quick task!"
                    generateRandomUsageTask()
                }
            }
        }
    }

    private fun observePreferencesSideEffects() {
        viewModelScope.launch {
            preferences.collect { prefs ->
                voiceEngine.updateTuning(prefs.parsedPersona, prefs.speechRate)
                voiceEngine.setHandsFreeEnabled(prefs.handsFreeListenEnabled)
                gestureEngine.setSensitivity(prefs.gestureSensitivity)
                restartProactiveLoop(prefs)
            }
        }
    }

    private fun observeConnectedAppSync() {
        viewModelScope.launch {
            appLinksState.collect { state ->
                if (state is UiDataState.Success) {
                    val allowedMap = state.data
                        .filter { it.readSharedMessages }
                        .associate { it.packageName to it.appName }
                    NotificationBridge.syncAllowedApps(app, allowedMap, enabled = true)
                }
            }
        }
    }

    private fun observeIncomingNotifications() {
        viewModelScope.launch {
            NotificationBridge.incomingMessages.collect { msg ->
                handleIncomingSharedMessage(
                    rawText = msg.text,
                    sourceHint = msg.appName,
                    interceptedMessage = msg,
                )
            }
        }
    }

    fun refreshNotificationAccess() {
        _hasNotificationAccess.value = NotificationBridge.isNotificationAccessGranted(app)
    }

    private fun scheduleGreetingCheck() {
        viewModelScope.launch {
            delay(1800L)
            if (hasGreeted) return@launch
            hasGreeted = true
            val prefs = preferences.value
            if (prefs.proactiveVoiceEnabled) {
                triggerProactiveCheckIn(silentIfDisabled = true)
            }
        }
    }

    private fun restartProactiveLoop(prefs: UserPreferences) {
        proactiveJob?.cancel()
        if (!prefs.proactiveVoiceEnabled) return
        proactiveJob = viewModelScope.launch {
            val intervalMs = prefs.proactiveIntervalSec.coerceIn(20, 600) * 1000L
            while (true) {
                delay(intervalMs)
                if (!voiceEngine.isSpeaking.value && !_aiThinking.value) {
                    if (prefs.autoUsageAnalysisEnabled) {
                        refreshUsageAnalysis(syncToCloud = false)
                        checkUsageBasedAutoCompletions()
                    }
                    triggerProactiveCheckIn(silentIfDisabled = true)
                }
            }
        }
    }

    fun onForegroundChanged(active: Boolean) {
        voiceEngine.setForegroundActive(active)
        if (active) {
            gestureEngine.start()
            refreshUsageAnalysis(syncToCloud = false)
            refreshNotificationAccess()
            if (preferences.value.autoUsageAnalysisEnabled) {
                checkUsageBasedAutoCompletions()
            }
        } else {
            gestureEngine.stop()
        }
    }

    fun refreshUsageAnalysis(syncToCloud: Boolean = true) {
        val report = UsageStatsHelper.readUsageReport(app, currentApps(), sessionStartMs)
        _usageReport.value = report
        if (syncToCloud) {
            viewModelScope.launch {
                repository.saveUsageSnapshot(report)
            }
        }
    }

    private fun checkUsageBasedAutoCompletions() {
        val report = _usageReport.value
        if (!report.hasUsagePermission) return
        val enabledPackages = currentApps().filter { it.usageTrackingEnabled }.map { it.packageName }.toSet()
        val matched = currentTasks().firstOrNull { task ->
            task.parsedStatus == TaskStatus.PENDING &&
                task.usageTriggerApp.isNotBlank() &&
                task.usageTriggerApp in enabledPackages &&
                report.topApps.any { it.packageName == task.usageTriggerApp && it.minutesToday >= 2 }
        } ?: return

        viewModelScope.launch {
            val result = repository.updateTaskStatus(matched.id, TaskStatus.COMPLETED, CompletionSource.USAGE_AUTO)
            if (result.isSuccess) {
                val appLabel = report.topApps.firstOrNull { it.packageName == matched.usageTriggerApp }?.appName
                    ?: matched.sourceAppName.ifBlank { "device usage" }
                val note = "I noticed your activity in $appLabel and marked \"${matched.title}\" done."
                repository.logConversation(ConversationRole.PROACTIVE, note, spoken = true)
                voiceEngine.speak(note)
                _snackbarEvents.tryEmit("Auto-completed via usage: ${matched.title}")
            }
        }
    }

    fun sendUserMessage(rawText: String, fromVoice: Boolean = false) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        _aiError.value = null
        viewModelScope.launch {
            repository.logConversation(
                role = ConversationRole.USER,
                text = clean,
                sourceApp = if (fromVoice) "Voice" else "Typed",
                spoken = fromVoice,
            )
            _aiThinking.value = true
            val result = aiEngine.interpretVoiceCommand(
                utterance = clean,
                pendingTasks = currentTasks().filter { it.parsedStatus == TaskStatus.PENDING },
                connectedApps = currentApps(),
                usageReport = _usageReport.value,
                persona = preferences.value.parsedPersona,
                recentHistory = currentHistory(),
            )
            _aiThinking.value = false
            result.onSuccess { decision ->
                when (decision.action) {
                    "CREATE_TASK" -> if (decision.taskTitle.isNotBlank()) {
                        repository.createTask(
                            title = decision.taskTitle,
                            description = decision.taskDescription,
                            origin = if (fromVoice) TaskOrigin.VOICE else TaskOrigin.MANUAL,
                            gestureType = decision.gestureType,
                            xpValue = decision.xpValue,
                        )
                    }
                    "COMPLETE_TASK" -> {
                        val target = currentTasks().firstOrNull { it.id == decision.targetTaskId }
                            ?: currentTasks().firstOrNull { it.parsedStatus == TaskStatus.PENDING }
                        if (target != null) {
                            repository.updateTaskStatus(target.id, TaskStatus.COMPLETED, CompletionSource.VOICE)
                        }
                    }
                    "GENERATE_RANDOM" -> launch { generateRandomUsageTask() }
                    "OPEN_APP" -> {
                        val match = currentApps().firstOrNull {
                            it.appName.equals(decision.targetAppName, ignoreCase = true)
                        }
                        if (match != null) {
                            val opened = UsageStatsHelper.openExternalApp(app, match.packageName)
                            if (!opened) _snackbarEvents.tryEmit("${match.appName} is not installed.")
                        }
                    }
                }
                repository.logConversation(
                    role = ConversationRole.AI,
                    text = decision.spokenReply,
                    suggestedTaskTitle = decision.taskTitle,
                    sourceApp = "PulseFlow AI",
                    spoken = true,
                )
                voiceEngine.speak(decision.spokenReply)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "AI could not respond right now."
                _aiError.value = msg
                _snackbarEvents.tryEmit(msg)
            }
        }
    }

    fun generateRandomUsageTask() {
        _aiError.value = null
        viewModelScope.launch {
            refreshUsageAnalysis(syncToCloud = false)
            _aiThinking.value = true
            val result = aiEngine.generateRandomTaskFromUsage(
                usageReport = _usageReport.value,
                existingTitles = currentTasks().map { it.title },
                connectedApps = currentApps(),
                persona = preferences.value.parsedPersona,
                timeOfDayLabel = UsageStatsHelper.timeOfDayLabel(),
            )
            _aiThinking.value = false
            result.onSuccess { suggestion ->
                val createRes = repository.createTask(
                    title = suggestion.title,
                    description = suggestion.description,
                    origin = TaskOrigin.AI_USAGE,
                    gestureType = suggestion.gestureType,
                    usageTriggerApp = suggestion.usageTriggerApp,
                    usageTriggerLabel = suggestion.usageTriggerLabel,
                    sourceAppName = "PulseFlow AI",
                    xpValue = suggestion.xpValue,
                )
                if (createRes.isSuccess) {
                    repository.logConversation(
                        role = ConversationRole.PROACTIVE,
                        text = suggestion.spokenIntro,
                        suggestedTaskTitle = suggestion.title,
                        sourceApp = "PulseFlow AI",
                        spoken = true,
                    )
                    voiceEngine.speak(suggestion.spokenIntro)
                    _snackbarEvents.tryEmit("AI added: ${suggestion.title}")
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Could not generate task right now."
                _aiError.value = msg
                _snackbarEvents.tryEmit(msg)
            }
        }
    }

    fun triggerProactiveCheckIn(silentIfDisabled: Boolean = false) {
        if (silentIfDisabled && !preferences.value.proactiveVoiceEnabled) return
        if (_aiThinking.value) return
        viewModelScope.launch {
            _aiThinking.value = true
            val lastAi = currentHistory().lastOrNull { it.parsedRole != ConversationRole.USER }?.text.orEmpty()
            val result = aiEngine.generateProactiveCheckIn(
                pendingTasks = currentTasks().filter { it.parsedStatus == TaskStatus.PENDING },
                usageReport = _usageReport.value,
                persona = preferences.value.parsedPersona,
                timeOfDayLabel = UsageStatsHelper.timeOfDayLabel(),
                lastAiMessage = lastAi,
            )
            _aiThinking.value = false
            result.onSuccess { checkIn ->
                if (checkIn.shouldSpeak && checkIn.spokenMessage.isNotBlank()) {
                    repository.logConversation(
                        role = ConversationRole.PROACTIVE,
                        text = checkIn.spokenMessage,
                        suggestedTaskTitle = checkIn.suggestedTaskTitle,
                        sourceApp = "PulseFlow AI",
                        spoken = true,
                    )
                    voiceEngine.speak(checkIn.spokenMessage)
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Proactive check-in unavailable."
                _aiError.value = msg
            }
        }
    }

    fun handleIncomingSharedMessage(
        rawText: String,
        sourceHint: String,
        interceptedMessage: InterceptedMessage? = null,
    ) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        _pendingSharedPrompt.value = PendingSharedPrompt(
            rawText = clean,
            sourceAppName = sourceHint.ifBlank { "Shared App" },
            analysis = null,
            isAnalyzing = true,
            interceptedMessage = interceptedMessage,
        )
        viewModelScope.launch {
            repository.logConversation(
                role = ConversationRole.SHARED,
                text = "From ${sourceHint.ifBlank { "another app" }}: \"$clean\"",
                sourceApp = sourceHint.ifBlank { "Shared App" },
                spoken = false,
            )
            val result = aiEngine.analyzeSharedMessage(
                sharedText = clean,
                sourceHint = sourceHint.ifBlank { "Shared App" },
                connectedApps = currentApps(),
                persona = preferences.value.parsedPersona,
            )
            result.onSuccess { analysis ->
                _pendingSharedPrompt.value = PendingSharedPrompt(
                    rawText = clean,
                    sourceAppName = analysis.sourceAppName,
                    analysis = analysis,
                    isAnalyzing = false,
                    interceptedMessage = interceptedMessage,
                )
                repository.logConversation(
                    role = ConversationRole.AI,
                    text = analysis.spokenQuestion,
                    suggestedTaskTitle = analysis.suggestedTaskTitle,
                    sourceApp = analysis.sourceAppName,
                    spoken = true,
                )
                voiceEngine.speak(analysis.spokenQuestion)
            }.onFailure { err ->
                _pendingSharedPrompt.value = null
                val msg = err.localizedMessage ?: "Could not analyze incoming message."
                _aiError.value = msg
                _snackbarEvents.tryEmit(msg)
            }
        }
    }

    fun sendDirectReply(prompt: PendingSharedPrompt, replyText: String) {
        val intercepted = prompt.interceptedMessage ?: return
        val sent = NotificationBridge.sendDirectReply(app, intercepted, replyText)
        if (sent) {
            voiceEngine.speak("Sent your reply to ${intercepted.sender}.")
            _snackbarEvents.tryEmit("Replied via ${intercepted.appName}")
            _pendingSharedPrompt.value = null
        } else {
            _snackbarEvents.tryEmit("Could not send direct reply. Opening SMS composer.")
            UsageStatsHelper.openSmsComposer(app, replyText)
            _pendingSharedPrompt.value = null
        }
    }

    fun acceptSharedTask(prompt: PendingSharedPrompt) {
        val analysis = prompt.analysis ?: return
        viewModelScope.launch {
            val title = analysis.suggestedTaskTitle.ifBlank { "Follow up on ${prompt.sourceAppName} message" }
            val res = repository.createTask(
                title = title,
                description = analysis.suggestedDescription,
                origin = TaskOrigin.SHARED_APP,
                gestureType = analysis.suggestedGesture,
                sourceAppName = analysis.sourceAppName,
                linkedMessageSnippet = prompt.rawText.take(400),
                xpValue = 45,
            )
            if (res.isSuccess) {
                voiceEngine.speak("Saved \"$title\" to your day. Use ${analysis.suggestedGesture.label} when it's done.")
                _snackbarEvents.tryEmit("Created task from ${analysis.sourceAppName}")
            }
            _pendingSharedPrompt.value = null
        }
    }

    fun dismissSharedPrompt() {
        _pendingSharedPrompt.value = null
    }

    fun createManualTask(title: String, description: String, gesture: GestureType, xp: Int) {
        viewModelScope.launch {
            val res = repository.createTask(
                title = title,
                description = description,
                origin = TaskOrigin.MANUAL,
                gestureType = gesture,
                xpValue = xp,
            )
            res.onSuccess {
                _snackbarEvents.tryEmit("Added \"$title\"")
            }.onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not save task.")
            }
        }
    }

    fun completeTask(task: TaskItem, source: CompletionSource) {
        gestureEngine.pulseHaptic()
        viewModelScope.launch {
            val nextStatus = if (task.parsedStatus == TaskStatus.COMPLETED && source == CompletionSource.TAP) {
                TaskStatus.PENDING
            } else {
                TaskStatus.COMPLETED
            }
            val nextSource = if (nextStatus == TaskStatus.COMPLETED) source else CompletionSource.NONE
            repository.updateTaskStatus(task.id, nextStatus, nextSource).onSuccess {
                if (nextStatus == TaskStatus.COMPLETED) {
                    _snackbarEvents.tryEmit("Completed \"${task.title}\" (+${task.xpValue} XP)")
                }
            }.onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Update failed.")
            }
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            repository.deleteTask(taskId).onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Delete failed.")
            }
        }
    }

    fun toggleAppLink(
        rule: AppLinkRule,
        autoSuggest: Boolean = rule.autoSuggestTasks,
        readShared: Boolean = rule.readSharedMessages,
        usageTrack: Boolean = rule.usageTrackingEnabled,
    ) {
        viewModelScope.launch {
            repository.updateAppLinkToggles(rule.id, autoSuggest, readShared, usageTrack).onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not update app rule.")
            }
        }
    }

    fun addCustomAppLink(appName: String, packageName: String, category: AppCategory) {
        viewModelScope.launch {
            repository.upsertAppLink(appName, packageName, category).onSuccess {
                _snackbarEvents.tryEmit("Connected $appName")
            }.onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not add app.")
            }
        }
    }

    fun removeAppLink(appId: String) {
        viewModelScope.launch {
            repository.deleteAppLink(appId).onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not remove app.")
            }
        }
    }

    fun updatePreferences(transform: (UserPreferences) -> UserPreferences) {
        val next = transform(preferences.value)
        viewModelScope.launch {
            repository.updatePreferences(next).onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not save settings.")
            }
        }
    }

    fun testAiVoice() {
        val persona = preferences.value.parsedPersona
        val sample = when (persona) {
            VoicePersona.WARM -> "Hey! I'm PulseFlow. I'll keep an eye on your flow and jump in whenever you need a hand."
            VoicePersona.ENERGETIC -> "Let's go! Ready to crush today's goals—just shake or swipe when you finish one!"
            VoicePersona.CALM -> "Take a slow breath. I'm quietly here whenever you want to review or clear your day."
        }
        voiceEngine.speak(sample)
    }

    fun dismissError() {
        _aiError.value = null
        voiceEngine.clearError()
    }

    override fun onCleared() {
        proactiveJob?.cancel()
        gestureEngine.stop()
        voiceEngine.release()
        super.onCleared()
    }
}
