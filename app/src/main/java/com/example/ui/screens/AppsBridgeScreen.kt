package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.AppCategory
import com.example.data.AppLinkRule
import com.example.data.LiveUsageReport
import com.example.data.UiDataState
import com.example.device.NotificationBridge
import com.example.device.UsageStatsHelper
import com.example.ui.theme.MintSuccess

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsBridgeScreen(
    usageReport: LiveUsageReport,
    hasNotificationAccess: Boolean,
    interceptedCount: Int,
    appLinksState: UiDataState<List<AppLinkRule>>,
    onRefreshUsage: () -> Unit,
    onToggleAppLink: (AppLinkRule, Boolean, Boolean, Boolean) -> Unit,
    onAddCustomApp: (String, String, AppCategory) -> Unit,
    onRemoveAppLink: (String) -> Unit,
    onAnalyzeSharedMessage: (text: String, sourceApp: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showAddAppSheet by remember { mutableStateOf(false) }
    var showShareTestSheet by remember { mutableStateOf(false) }

    val apps = (appLinksState as? UiDataState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Apps & Usage Bridge",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Choose how other apps share messages & usage cues",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Device Usage Permission & Live Breakdown Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (usageReport.hasUsagePermission) {
                        MintSuccess.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (usageReport.hasUsagePermission) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.Analytics
                            },
                            contentDescription = null,
                            tint = if (usageReport.hasUsagePermission) {
                                MintSuccess
                            } else {
                                MaterialTheme.colorScheme.secondary
                            },
                            modifier = Modifier.size(22.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (usageReport.hasUsagePermission) {
                                    "Usage Access Active"
                                } else {
                                    "Usage Access Needed"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (usageReport.hasUsagePermission) {
                                    "${usageReport.totalMinutesToday} min analyzed across apps today"
                                } else {
                                    "Grant Usage Access so AI can detect completed tasks from app time."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onRefreshUsage,
                            modifier = Modifier.testTag("refresh_usage_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh usage analysis",
                            )
                        }
                    }

                    if (usageReport.topApps.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        val maxMins = usageReport.topApps.maxOf { it.minutesToday }.coerceAtLeast(1)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            usageReport.topApps.take(5).forEach { entry ->
                                val fraction = (entry.minutesToday.toFloat() / maxMins).coerceIn(0.08f, 1f)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = entry.appName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "${entry.minutesToday}m",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(fraction)
                                                .height(7.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(MaterialTheme.colorScheme.primary),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!usageReport.hasUsagePermission) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = { UsageStatsHelper.openUsageAccessSettings(context) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("grant_usage_access_button"),
                        ) {
                            Text("Open Usage Access Settings")
                        }
                    }
                }
            }
        }

        // Real-time Background Notification & Message Reader Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (hasNotificationAccess) {
                        MintSuccess.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (hasNotificationAccess) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.NotificationsActive
                            },
                            contentDescription = null,
                            tint = if (hasNotificationAccess) {
                                MintSuccess
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            },
                            modifier = Modifier.size(22.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasNotificationAccess) {
                                    "Auto Message Reader Active"
                                } else {
                                    "Enable Notification Access"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (hasNotificationAccess) {
                                    "$interceptedCount live messages read from allowed apps"
                                } else {
                                    "Lets AI automatically read Facebook, Messenger, Messages & WhatsApp notifications and ask before replying."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!hasNotificationAccess) {
                            Button(
                                onClick = { NotificationBridge.openNotificationAccessSettings(context) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("grant_notification_access_button"),
                            ) {
                                Text("Enable Listener")
                            }
                        } else {
                            OutlinedButton(
                                onClick = { NotificationBridge.openNotificationAccessSettings(context) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("manage_notification_access_button"),
                            ) {
                                Text("Manage Access")
                            }
                        }
                        FilledTonalButton(
                            onClick = { showShareTestSheet = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("analyze_message_bridge_button"),
                        ) {
                            Text("Test Message")
                        }
                    }
                }
            }
        }

        // Compliant Share-Sheet Message Bridge Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Tip: You can also Share any message directly to PulseFlow. Toggle \"Allow AI to read shared messages\" below per app.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Connected apps section header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "CONNECTED APPS (${apps.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { showAddAppSheet = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("add_custom_app_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add App")
                }
            }
        }

        items(apps, key = { it.id }) { rule ->
            AppLinkCard(
                rule = rule,
                isInstalled = UsageStatsHelper.isPackageInstalled(context, rule.packageName),
                onOpen = { UsageStatsHelper.openExternalApp(context, rule.packageName) },
                onToggleAutoSuggest = { onToggleAppLink(rule, it, rule.readSharedMessages, rule.usageTrackingEnabled) },
                onToggleReadShared = { onToggleAppLink(rule, rule.autoSuggestTasks, it, rule.usageTrackingEnabled) },
                onToggleUsageTrack = { onToggleAppLink(rule, rule.autoSuggestTasks, rule.readSharedMessages, it) },
                onRemove = { onRemoveAppLink(rule.id) },
            )
        }
    }

    if (showAddAppSheet) {
        AddCustomAppSheet(
            onDismiss = { showAddAppSheet = false },
            onSave = { name, pkg, cat ->
                onAddCustomApp(name, pkg, cat)
                showAddAppSheet = false
            },
        )
    }

    if (showShareTestSheet) {
        AnalyzeMessageSheet(
            connectedApps = apps,
            onDismiss = { showShareTestSheet = false },
            onAnalyze = { text, source ->
                onAnalyzeSharedMessage(text, source)
                showShareTestSheet = false
            },
        )
    }
}

@Composable
private fun AppLinkCard(
    rule: AppLinkRule,
    isInstalled: Boolean,
    onOpen: () -> Unit,
    onToggleAutoSuggest: (Boolean) -> Unit,
    onToggleReadShared: (Boolean) -> Unit,
    onToggleUsageTrack: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = rule.appName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${rule.parsedCategory.label} · ${if (isInstalled) "Installed" else "Share-ready"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isInstalled) MintSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row {
                    if (isInstalled) {
                        IconButton(onClick = onOpen) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "Open ${rule.appName}",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    IconButton(onClick = onRemove) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Remove ${rule.appName}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            PermissionToggleRow("Auto-suggest tasks from activity", rule.autoSuggestTasks, onToggleAutoSuggest)
            PermissionToggleRow("Allow AI to read shared messages", rule.readSharedMessages, onToggleReadShared)
            PermissionToggleRow("Analyze foreground usage", rule.usageTrackingEnabled, onToggleUsageTrack)
        }
    }
}

@Composable
private fun PermissionToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCustomAppSheet(
    onDismiss: () -> Unit,
    onSave: (String, String, AppCategory) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("") }
    var pkg by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(AppCategory.SOCIAL) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Connect Custom App", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("App name (e.g. Telegram)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = pkg,
                onValueChange = { pkg = it.take(160) },
                label = { Text("Package ID (e.g. org.telegram.messenger)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AppCategory.entries) { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat.label) },
                    )
                }
            }
            Button(
                onClick = {
                    if (name.isNotBlank() && pkg.isNotBlank()) onSave(name.trim(), pkg.trim(), category)
                },
                enabled = name.isNotBlank() && pkg.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text("Connect App")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnalyzeMessageSheet(
    connectedApps: List<AppLinkRule>,
    onDismiss: () -> Unit,
    onAnalyze: (String, String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var messageText by remember { mutableStateOf("") }
    val sourceOptions = remember(connectedApps) {
        connectedApps.map { it.appName }.ifEmpty { listOf("Messages", "Facebook", "Messenger") }
    }
    var selectedSource by remember { mutableStateOf(sourceOptions.first()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Send Message to AI", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Paste a message from any app so PulseFlow reads it aloud and asks whether to add a task or reply.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sourceOptions.take(6)) { app ->
                    FilterChip(
                        selected = selectedSource == app,
                        onClick = { selectedSource = app },
                        label = { Text(app) },
                    )
                }
            }
            OutlinedTextField(
                value = messageText,
                onValueChange = { messageText = it.take(800) },
                label = { Text("Message content") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shared_message_input"),
            )
            Button(
                onClick = {
                    if (messageText.isNotBlank()) onAnalyze(messageText.trim(), selectedSource)
                },
                enabled = messageText.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("submit_shared_message_button"),
            ) {
                Text("Read & Analyze with AI")
            }
        }
    }
}
