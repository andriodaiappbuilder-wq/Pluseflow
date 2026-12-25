package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AiOrbMode
import com.example.data.CompletionSource
import com.example.data.ConversationEntry
import com.example.data.ConversationRole
import com.example.data.TaskItem
import com.example.data.TaskStatus
import com.example.data.UiDataState
import com.example.data.UserPreferences
import com.example.device.UsageStatsHelper
import com.example.ui.PendingSharedPrompt
import com.example.ui.components.AmbientOrb
import com.example.ui.components.GestureTaskCard

@Composable
fun PulseHomeScreen(
    tasksState: UiDataState<List<TaskItem>>,
    conversationState: UiDataState<List<ConversationEntry>>,
    preferences: UserPreferences,
    isSpeaking: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    rmsLevel: Float,
    tiltNormalized: Float,
    partialTranscript: String,
    aiError: String?,
    lastGestureBanner: String?,
    pendingSharedPrompt: PendingSharedPrompt?,
    totalUsageMinutes: Int,
    hasUsagePermission: Boolean,
    hasMicPermission: Boolean,
    onRequestMicPermission: () -> Unit,
    onOrbTap: () -> Unit,
    onToggleProactiveVoice: () -> Unit,
    onToggleHandsFree: () -> Unit,
    onSendTypedMessage: (String) -> Unit,
    onGenerateRandomTask: () -> Unit,
    onSpeakCheckInNow: () -> Unit,
    onCompleteTask: (TaskItem, CompletionSource) -> Unit,
    onAcceptSharedTask: (PendingSharedPrompt) -> Unit,
    onSendDirectReply: (PendingSharedPrompt, String) -> Unit,
    onDismissSharedPrompt: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var commandDraft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val orbMode = when {
        isThinking -> AiOrbMode.THINKING
        isSpeaking -> AiOrbMode.SPEAKING
        isListening -> AiOrbMode.LISTENING
        else -> AiOrbMode.IDLE
    }

    val nextPendingTask = (tasksState as? UiDataState.Success)
        ?.data
        ?.firstOrNull { it.parsedStatus == TaskStatus.PENDING }

    val messages = (conversationState as? UiDataState.Success)?.data.orEmpty()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size.coerceAtMost(messages.size))
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top bar with mode toggles
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = "PulseFlow",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = if (hasUsagePermission) {
                                "$totalUsageMinutes min analyzed today"
                            } else {
                                "In-app flow · ${UsageStatsHelper.timeOfDayLabel()}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = onToggleProactiveVoice,
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = if (preferences.proactiveVoiceEnabled) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                contentColor = if (preferences.proactiveVoiceEnabled) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            ),
                            modifier = Modifier.testTag("toggle_proactive_voice"),
                        ) {
                            Icon(
                                imageVector = if (preferences.proactiveVoiceEnabled) {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeOff
                                },
                                contentDescription = "Toggle spontaneous AI voice",
                            )
                        }

                        IconButton(
                            onClick = {
                                if (!hasMicPermission) onRequestMicPermission() else onToggleHandsFree()
                            },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = if (preferences.handsFreeListenEnabled && hasMicPermission) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                contentColor = if (preferences.handsFreeListenEnabled && hasMicPermission) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            ),
                            modifier = Modifier.testTag("toggle_hands_free"),
                        ) {
                            Icon(
                                imageVector = if (preferences.handsFreeListenEnabled && hasMicPermission) {
                                    Icons.Rounded.Mic
                                } else {
                                    Icons.Rounded.MicOff
                                },
                                contentDescription = "Toggle hands-free listening",
                            )
                        }
                    }
                }
            }

            // Error banner if AI / voice failed
            if (!aiError.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = aiError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onDismissError) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss error",
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Incoming shared message prompt card
            if (pendingSharedPrompt != null) {
                item {
                    SharedPromptBanner(
                        prompt = pendingSharedPrompt,
                        onAccept = { onAcceptSharedTask(pendingSharedPrompt) },
                        onDirectReply = { replyText -> onSendDirectReply(pendingSharedPrompt, replyText) },
                        onReply = {
                            val draft = pendingSharedPrompt.analysis?.replyDraft.orEmpty()
                            UsageStatsHelper.openSmsComposer(context, draft)
                            onDismissSharedPrompt()
                        },
                        onDismiss = onDismissSharedPrompt,
                    )
                }
            }

            // Central Ambient AI Voice Orb stage
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AmbientOrb(
                        mode = orbMode,
                        rmsLevel = rmsLevel,
                        tiltNormalized = tiltNormalized,
                        onClick = {
                            if (!hasMicPermission && !isSpeaking) onRequestMicPermission() else onOrbTap()
                        },
                        size = 188.dp,
                    )

                    val statusText = when {
                        isThinking -> "Thinking through your day…"
                        isSpeaking -> "Speaking naturally — tap orb to pause"
                        isListening && partialTranscript.isNotBlank() -> "\"$partialTranscript\""
                        isListening -> "Listening in real time…"
                        preferences.handsFreeListenEnabled -> "Always-listening armed · Say a command"
                        else -> "Tap orb to talk or let me chime in"
                    }
                    val statusTint = when (orbMode) {
                        AiOrbMode.SPEAKING -> MaterialTheme.colorScheme.secondary
                        AiOrbMode.LISTENING -> MaterialTheme.colorScheme.primary
                        AiOrbMode.THINKING -> MaterialTheme.colorScheme.tertiary
                        AiOrbMode.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelLarge,
                        color = statusTint,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = onGenerateRandomTask,
                            enabled = !isThinking,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("home_surprise_task_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Surprise Task")
                        }

                        OutlinedButton(
                            onClick = onSpeakCheckInNow,
                            enabled = !isThinking,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("speak_checkin_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Check In")
                        }
                    }
                }
            }

            // Live hardware gesture confirmation pill
            item {
                AnimatedVisibility(
                    visible = !lastGestureBanner.isNullOrBlank(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = lastGestureBanner.orEmpty(),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            // Next Gesture Task Spotlight
            if (nextPendingTask != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "UP NEXT · TRY THE GESTURE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        GestureTaskCard(
                            task = nextPendingTask,
                            onComplete = { src -> onCompleteTask(nextPendingTask, src) },
                        )
                    }
                }
            }

            // Conversation feed header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "LIVE VOICE STREAM",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = preferences.parsedPersona.label + " voice",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            if (messages.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "PulseFlow will speak up on its own with natural nudges, or say \"add a task to stretch after browsing\" anytime.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                items(messages.takeLast(14), key = { it.id }) { entry ->
                    ConversationBubble(entry = entry)
                }
            }
        }

        // Bottom real-time command input bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = commandDraft,
                    onValueChange = { commandDraft = it },
                    placeholder = { Text("Ask AI or create a gesture task…") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (commandDraft.isNotBlank()) {
                                onSendTypedMessage(commandDraft)
                                commandDraft = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_input_field"),
                )
                IconButton(
                    onClick = {
                        if (commandDraft.isNotBlank()) {
                            onSendTypedMessage(commandDraft)
                            commandDraft = ""
                        }
                    },
                    enabled = commandDraft.isNotBlank() && !isThinking,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier.testTag("send_command_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send command",
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationBubble(entry: ConversationEntry) {
    val isUser = entry.parsedRole == ConversationRole.USER
    val isProactive = entry.parsedRole == ConversationRole.PROACTIVE
    val isShared = entry.parsedRole == ConversationRole.SHARED

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 18.dp,
            ),
            color = when {
                isUser -> MaterialTheme.colorScheme.primaryContainer
                isProactive -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                isShared -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                else -> MaterialTheme.colorScheme.surfaceContainer
            },
            border = BorderStroke(
                width = 1.dp,
                color = when {
                    isProactive -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                    isShared -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                },
            ),
            modifier = Modifier.fillMaxWidth(0.86f),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = when {
                        isUser -> "YOU"
                        isProactive -> "SPONTANEOUS AI"
                        isShared -> "SHARED · ${entry.sourceApp.uppercase()}"
                        else -> "PULSEFLOW AI"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        isUser -> MaterialTheme.colorScheme.primary
                        isProactive -> MaterialTheme.colorScheme.secondary
                        isShared -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = entry.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun SharedPromptBanner(
    prompt: PendingSharedPrompt,
    onAccept: () -> Unit,
    onDirectReply: (String) -> Unit,
    onReply: () -> Unit,
    onDismiss: () -> Unit,
) {
    val canDirectReply = prompt.interceptedMessage?.canDirectReply == true
    var replyDraft by remember(prompt.rawText, prompt.analysis?.replyDraft) {
        mutableStateOf(prompt.analysis?.replyDraft.orEmpty())
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shared_prompt_banner"),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = if (prompt.interceptedMessage != null) {
                        "Live from ${prompt.sourceAppName}"
                    } else {
                        "Shared from ${prompt.sourceAppName}"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss message prompt",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (prompt.isAnalyzing) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        text = "Reading message with AI…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            } else {
                val analysis = prompt.analysis
                Text(
                    text = analysis?.spokenQuestion ?: prompt.rawText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!analysis?.suggestedTaskTitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Suggested task: ${analysis?.suggestedTaskTitle} (${analysis?.suggestedGesture?.label})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                if (canDirectReply) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = replyDraft,
                        onValueChange = { replyDraft = it },
                        label = { Text("Direct reply") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("direct_reply_input"),
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onAccept,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("accept_shared_task_button"),
                    ) {
                        Text("Add Task")
                    }
                    if (canDirectReply) {
                        OutlinedButton(
                            onClick = { onDirectReply(replyDraft) },
                            enabled = replyDraft.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("send_direct_reply_button"),
                        ) {
                            Text("Send Reply")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onReply,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("reply_shared_message_button"),
                        ) {
                            Text("Draft SMS Reply")
                        }
                    }
                }
            }
        }
    }
}
