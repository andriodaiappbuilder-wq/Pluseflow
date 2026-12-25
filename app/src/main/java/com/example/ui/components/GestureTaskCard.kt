package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.CompletionSource
import com.example.data.GestureType
import com.example.data.TaskItem
import com.example.data.TaskOrigin
import com.example.data.TaskStatus
import com.example.ui.theme.MintSuccess
import com.example.ui.theme.MintSuccessContainer
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GestureTaskCard(
    task: TaskItem,
    onComplete: (CompletionSource) -> Unit,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember(task.id) { Animatable(0f) }
    val isDone = task.parsedStatus == TaskStatus.COMPLETED

    val accentColor = when {
        isDone -> MintSuccess
        task.parsedOrigin == TaskOrigin.AI_USAGE -> MaterialTheme.colorScheme.secondary
        task.parsedOrigin == TaskOrigin.SHARED_APP -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    val gestureIcon: ImageVector = when (task.parsedGesture) {
        GestureType.SWIPE_RIGHT -> Icons.AutoMirrored.Rounded.ArrowForward
        GestureType.DOUBLE_TAP -> Icons.Rounded.TouchApp
        GestureType.SHAKE -> Icons.Rounded.Vibration
        GestureType.TILT_LEFT -> Icons.Rounded.ScreenRotation
        GestureType.LONG_PRESS -> Icons.Rounded.PhoneAndroid
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("task_card_${task.id}"),
    ) {
        // Reveal background behind swipe gesture
        if (!isDone) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MintSuccessContainer),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MintSuccess,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "Release to complete",
                        style = MaterialTheme.typography.labelLarge,
                        color = MintSuccess,
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (isDone) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (isDone) {
                    MintSuccess.copy(alpha = 0.25f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                },
            ),
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .pointerInput(task.id, isDone) {
                    if (isDone) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (offsetX.value > 180f) {
                                onComplete(CompletionSource.GESTURE)
                            }
                            scope.launch {
                                offsetX.animateTo(0f, spring(stiffness = 380f))
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                offsetX.animateTo(0f, spring(stiffness = 380f))
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val next = (offsetX.value + dragAmount).coerceIn(0f, 320f)
                            scope.launch { offsetX.snapTo(next) }
                        },
                    )
                }
                .combinedClickable(
                    onClick = { onComplete(CompletionSource.TAP) },
                    onDoubleClick = { if (!isDone) onComplete(CompletionSource.GESTURE) },
                    onLongClick = { if (!isDone) onComplete(CompletionSource.GESTURE) },
                ),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Origin Badge
                    OriginPill(task = task)

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = accentColor.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = "+${task.xpValue} XP",
                                style = MaterialTheme.typography.labelSmall,
                                color = accentColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        if (onDelete != null) {
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("delete_task_${task.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete task",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = if (isDone) "Completed" else "Pending",
                        tint = if (isDone) MintSuccess else accentColor.copy(alpha = 0.45f),
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isDone) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (task.description.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = task.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (task.linkedMessageSnippet.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    ) {
                        Text(
                            text = "\"${task.linkedMessageSnippet}\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = gestureIcon,
                            contentDescription = null,
                            tint = if (isDone) MintSuccess else accentColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (isDone) {
                                "Done via ${task.parsedCompletedBy.label}"
                            } else {
                                task.parsedGesture.cue
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isDone) MintSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (task.usageTriggerLabel.isNotBlank() && !isDone) {
                        Text(
                            text = task.usageTriggerLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OriginPill(task: TaskItem) {
    val (label, icon, tint) = when (task.parsedOrigin) {
        TaskOrigin.AI_USAGE -> Triple("AI Usage", Icons.Rounded.AutoAwesome, MaterialTheme.colorScheme.secondary)
        TaskOrigin.SHARED_APP -> Triple(
            task.sourceAppName.ifBlank { "Shared App" },
            Icons.Rounded.Share,
            MaterialTheme.colorScheme.tertiary,
        )
        TaskOrigin.VOICE -> Triple("Voice", Icons.Rounded.Mic, MaterialTheme.colorScheme.primary)
        TaskOrigin.MANUAL -> Triple("Daily", Icons.Rounded.CheckCircle, MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = tint,
        )
    }
}
