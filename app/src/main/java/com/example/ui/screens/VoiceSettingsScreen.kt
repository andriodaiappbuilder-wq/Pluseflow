package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.UserPreferences
import com.example.data.VoicePersona

@Composable
fun VoiceSettingsScreen(
    userEmail: String?,
    preferences: UserPreferences,
    hasMicPermission: Boolean,
    voiceStatus: String,
    onRequestMicPermission: () -> Unit,
    onUpdatePreferences: ((UserPreferences) -> UserPreferences) -> Unit,
    onTestVoice: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Voice & Autonomy",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = voiceStatus,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        // Real-time Speaking & Listening Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Real-Time Voice",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    SettingSwitchRow(
                        title = "Speak spontaneously (Proactive AI)",
                        subtitle = "AI chimes in naturally without waiting for a button tap.",
                        checked = preferences.proactiveVoiceEnabled,
                        onCheckedChange = { enabled ->
                            onUpdatePreferences { it.copy(proactiveVoiceEnabled = enabled) }
                        },
                    )

                    if (preferences.proactiveVoiceEnabled) {
                        Column {
                            Text(
                                text = "Check-in cadence: every ${preferences.proactiveIntervalSec}s",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Slider(
                                value = preferences.proactiveIntervalSec.toFloat(),
                                onValueChange = { secs ->
                                    onUpdatePreferences { it.copy(proactiveIntervalSec = secs.toInt()) }
                                },
                                valueRange = 25f..300f,
                            )
                        }
                    }

                    SettingSwitchRow(
                        title = "Hands-free always listening",
                        subtitle = "Auto-restarts mic after AI finishes speaking.",
                        checked = preferences.handsFreeListenEnabled && hasMicPermission,
                        onCheckedChange = { enabled ->
                            if (enabled && !hasMicPermission) {
                                onRequestMicPermission()
                            } else {
                                onUpdatePreferences { it.copy(handsFreeListenEnabled = enabled) }
                            }
                        },
                    )

                    if (!hasMicPermission) {
                        FilledTonalButton(
                            onClick = onRequestMicPermission,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("grant_mic_button"),
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Grant Microphone Permission")
                        }
                    }
                }
            }
        }

        // Persona & Natural Speech Tuning
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Voice Personality",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoicePersona.entries.forEach { persona ->
                            FilterChip(
                                selected = preferences.parsedPersona == persona,
                                onClick = {
                                    onUpdatePreferences { it.copy(voicePersona = persona.name) }
                                },
                                label = { Text(persona.label) },
                            )
                        }
                    }

                    Column {
                        Text(
                            text = "Speaking pace: ${"%.2f".format(preferences.speechRate)}x",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Slider(
                            value = preferences.speechRate.toFloat(),
                            onValueChange = { rate ->
                                onUpdatePreferences { it.copy(speechRate = rate.toDouble()) }
                            },
                            valueRange = 0.7f..1.4f,
                        )
                    }

                    Button(
                        onClick = onTestVoice,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_ai_voice_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Preview Natural Voice")
                    }
                }
            }
        }

        // Gesture & Usage Sensitivity
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Sensors & Usage Detection",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    SettingSwitchRow(
                        title = "Auto-complete via device usage",
                        subtitle = "Mark tasks done automatically when tracked app activity matches.",
                        checked = preferences.autoUsageAnalysisEnabled,
                        onCheckedChange = { enabled ->
                            onUpdatePreferences { it.copy(autoUsageAnalysisEnabled = enabled) }
                        },
                    )

                    Column {
                        Text(
                            text = "Shake & tilt sensitivity: ${"%.1f".format(preferences.gestureSensitivity)}x",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Slider(
                            value = preferences.gestureSensitivity.toFloat(),
                            onValueChange = { sens ->
                                onUpdatePreferences { it.copy(gestureSensitivity = sens.toDouble()) }
                            },
                            valueRange = 0.6f..1.8f,
                        )
                    }
                }
            }
        }

        // Account Footer
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Signed in",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = userEmail ?: "Google Account",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("sign_out_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
