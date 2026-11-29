package com.example.ui

import android.graphics.Bitmap
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.LinearProgressIndicator
import com.example.R
import com.example.data.AppUpdatePhase
import com.example.data.AppUpdateUiState
import com.example.data.DownloadedFileItem
import com.example.data.NocAlertItem
import com.example.data.NocPreferences
import com.example.data.NocSnapshot
import com.example.updates.AppUpdateManager
import com.example.ui.theme.NocAmber
import com.example.ui.theme.NocBlue
import com.example.ui.theme.NocGreen
import com.example.ui.theme.NocOrange
import com.example.ui.theme.NocRed
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadChooserSheet(
    allowMultiple: Boolean,
    hasLocationPermission: Boolean = true,
    onDismiss: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickMedia: () -> Unit,
    onPickFiles: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.upload_chooser_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (allowMultiple) {
                    "Choose a source to upload one or more attachments"
                } else {
                    "Choose a source to upload an attachment"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (hasLocationPermission) NocGreen.copy(alpha = 0.10f) else NocAmber.copy(alpha = 0.12f),
                border = BorderStroke(
                    1.dp,
                    if (hasLocationPermission) NocGreen.copy(alpha = 0.35f) else NocAmber.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = if (hasLocationPermission) NocGreen else NocAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (hasLocationPermission) {
                            "GPS Camera active: stamps live location, address & timestamp"
                        } else {
                            "GPS Camera will request location access to stamp coordinates & time"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            UploadSourceRow(
                icon = Icons.Filled.CameraAlt,
                title = stringResource(R.string.upload_camera),
                subtitle = "Captures site photo stamped with GPS location & timestamp",
                tag = "upload_source_camera",
                onClick = onTakePhoto
            )
            UploadSourceRow(
                icon = Icons.Filled.PhotoLibrary,
                title = stringResource(R.string.upload_gallery),
                subtitle = "Zero-permission Android Photo Picker",
                tag = "upload_source_gallery",
                onClick = onPickMedia
            )
            UploadSourceRow(
                icon = Icons.Filled.FolderOpen,
                title = stringResource(R.string.upload_files),
                subtitle = "PDFs, CSVs, logs, or documents",
                tag = "upload_source_files",
                onClick = onPickFiles
            )
        }
    }
}

@Composable
private fun UploadSourceRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .testTag(tag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = NocOrange.copy(alpha = 0.14f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = NocOrange,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsSheet(
    downloads: List<DownloadedFileItem>,
    onDismiss: () -> Unit,
    onOpen: (DownloadedFileItem) -> Unit,
    onShare: (DownloadedFileItem) -> Unit,
    onDelete: (String) -> Unit,
    onClearAll: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Downloads & Exports",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Saved to Downloads/CristalinaNOC",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (downloads.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.testTag("clear_downloads_button")
                    ) {
                        Text("Clear list")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (downloads.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Description,
                            contentDescription = "No downloads yet",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No downloaded files yet",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "CSV exports from NOC Suite and portal attachments will appear here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(downloads, key = { it.id }) { item ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpen(item) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Description,
                                    contentDescription = item.fileName,
                                    tint = NocBlue,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.fileName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sizeLabel = formatBytes(item.sizeBytes)
                                    val timeLabel = DateUtils.getRelativeTimeSpanString(
                                        item.timestamp,
                                        System.currentTimeMillis(),
                                        DateUtils.MINUTE_IN_MILLIS
                                    )
                                    Text(
                                        text = "$sizeLabel • $timeLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onOpen(item) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.OpenInNew,
                                        contentDescription = "Open file"
                                    )
                                }
                                IconButton(
                                    onClick = { onShare(item) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Share,
                                        contentDescription = "Share file"
                                    )
                                }
                                IconButton(
                                    onClick = { onDelete(item.id) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Remove from list"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlertsAndSettingsSheet(
    snapshot: NocSnapshot,
    preferences: NocPreferences,
    hasNotificationPermission: Boolean,
    onDismiss: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onToggleNocScript: (Boolean) -> Unit,
    onUpdateNotificationPrefs: (
        notifyNew: Boolean?,
        notifyOverdue: Boolean?,
        notifyCritical: Boolean?,
        notifyDownloads: Boolean?,
        syncMinutes: Int?
    ) -> Unit,
    onSendTestNotification: () -> Unit,
    onOpenComplaint: (String) -> Unit,
    onClearAlerts: () -> Unit,
    effectiveUpdateUrl: String = "",
    isCheckingUpdate: Boolean = false,
    onSaveUpdateSettings: (String, Boolean) -> Unit = { _, _ -> },
    onCheckForUpdate: (String) -> Unit = {},
    onLockApp: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "NOC Push Alerts & Suite",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (snapshot.mounted) {
                            "Queue: ${snapshot.totalOpen} open • ${snapshot.overdueCount} overdue • ${snapshot.criticalCount} critical"
                        } else {
                            "Waiting for Cristalina /Complaints data"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Notification Permission Card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (hasNotificationPermission) {
                    NocGreen.copy(alpha = 0.1f)
                } else {
                    NocAmber.copy(alpha = 0.14f)
                },
                border = BorderStroke(
                    1.dp,
                    if (hasNotificationPermission) NocGreen.copy(alpha = 0.35f) else NocAmber.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (hasNotificationPermission) {
                            Icons.Filled.NotificationsActive
                        } else {
                            Icons.Filled.NotificationsOff
                        },
                        contentDescription = "Notification permission status",
                        tint = if (hasNotificationPermission) NocGreen else NocAmber
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasNotificationPermission) {
                                "Push Notifications Enabled"
                            } else {
                                "Push Permission Required"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (hasNotificationPermission) {
                                "Instant alerts for new tickets, overdue SLAs, and CSV downloads."
                            } else {
                                "Enable Android notifications so NOC alerts reach your status bar."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!hasNotificationPermission) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRequestNotificationPermission,
                            modifier = Modifier.testTag("grant_notifications_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = NocOrange)
                        ) {
                            Text("Enable")
                        }
                    }
                }
            }

            // Test notification button + NOC script master switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSendTestNotification,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("send_test_notification_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = NocOrange)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Notifications,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Send Test Alert")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            SettingSwitchRow(
                title = "Statiq NOC Suite v5.1 Script",
                subtitle = "Critical Filters toolbar + NOC Dashboard + CSV/WhatsApp exports",
                checked = preferences.nocScriptEnabled,
                tag = "toggle_noc_script",
                onCheckedChange = onToggleNocScript
            )
            SettingSwitchRow(
                title = "New Complaint Push Alerts",
                subtitle = "Alert immediately when new complaints appear in queue",
                checked = preferences.notifyOnNewTickets,
                tag = "toggle_notify_new",
                onCheckedChange = { onUpdateNotificationPrefs(it, null, null, null, null) }
            )
            SettingSwitchRow(
                title = "Overdue SLA Alerts",
                subtitle = "Alert when overdue complaint count increases or on sync checks",
                checked = preferences.notifyOnOverdue,
                tag = "toggle_notify_overdue",
                onCheckedChange = { onUpdateNotificationPrefs(null, it, null, null, null) }
            )
            SettingSwitchRow(
                title = "Critical Priority Alerts",
                subtitle = "Alert when new critical complaints are flagged",
                checked = preferences.notifyOnCritical,
                tag = "toggle_notify_critical",
                onCheckedChange = { onUpdateNotificationPrefs(null, null, it, null, null) }
            )
            SettingSwitchRow(
                title = "Download Completion Alerts",
                subtitle = "Notify when CSV reports or portal files finish saving",
                checked = preferences.notifyOnDownloads,
                tag = "toggle_notify_downloads",
                onCheckedChange = { onUpdateNotificationPrefs(null, null, null, it, null) }
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Background SLA Monitor Interval",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 60 to "1 hour").forEach { (mins, label) ->
                        FilterChip(
                            selected = preferences.backgroundSyncMinutes == mins,
                            onClick = { onUpdateNotificationPrefs(null, null, null, null, mins) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("sync_interval_$mins")
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Alert History (${preferences.alerts.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (preferences.alerts.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAlerts,
                        modifier = Modifier.testTag("clear_alerts_button")
                    ) {
                        Text("Clear")
                    }
                }
            }

            if (preferences.alerts.isEmpty()) {
                Text(
                    text = "No alerts recorded yet. Live queue detections and test alerts will appear here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                preferences.alerts.take(12).forEach { alert ->
                    AlertHistoryCard(
                        alert = alert,
                        onClick = {
                            if (alert.ticketId.isNotBlank()) {
                                onOpenComplaint(alert.ticketId)
                            }
                            onDismiss()
                        }
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            // App Updates (GitHub Releases) Card
            var updateUrlDraft by remember(effectiveUpdateUrl) {
                mutableStateOf(effectiveUpdateUrl)
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "App Updates (GitHub Releases)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Installed: v${AppUpdateManager.currentVersionName()} (code ${AppUpdateManager.currentVersionCode()})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = updateUrlDraft,
                        onValueChange = { updateUrlDraft = it },
                        label = { Text("GitHub Repo or version.json URL") },
                        placeholder = { Text("yourname/cristalina-releases") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update_manifest_url_input")
                    )

                    SettingSwitchRow(
                        title = "Auto-check for updates on launch",
                        subtitle = "Checks GitHub version.json automatically when app opens",
                        checked = preferences.autoCheckUpdates,
                        tag = "toggle_auto_check_updates",
                        onCheckedChange = { enabled ->
                            onSaveUpdateSettings(updateUrlDraft, enabled)
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSaveUpdateSettings(updateUrlDraft, preferences.autoCheckUpdates) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("save_update_url_button")
                        ) {
                            Text("Save URL")
                        }
                        Button(
                            onClick = {
                                onSaveUpdateSettings(updateUrlDraft, preferences.autoCheckUpdates)
                                onCheckForUpdate(updateUrlDraft)
                            },
                            enabled = !isCheckingUpdate,
                            colors = ButtonDefaults.buttonColors(containerColor = NocOrange),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("check_update_now_button")
                        ) {
                            Text(if (isCheckingUpdate) "Checking…" else "Check Update")
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            OutlinedButton(
                onClick = onLockApp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("lock_app_button")
            ) {
                Text(stringResource(R.string.action_lock_app))
            }
            Text(
                text = stringResource(R.string.designed_by_credit),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            )
        }
    }
}

@Composable
fun AppUpdateDialog(
    state: AppUpdateUiState,
    onDismiss: () -> Unit,
    onStartUpdate: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onRetryInstall: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {
            if (!state.forceUpdate && state.phase != AppUpdatePhase.DOWNLOADING) {
                onDismiss()
            }
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (state.forceUpdate) "Required App Update" else "New Version Available",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "v${AppUpdateManager.currentVersionName()} (${AppUpdateManager.currentVersionCode()})  →  v${state.remoteVersionName} (${state.remoteVersionCode})",
                    style = MaterialTheme.typography.labelMedium,
                    color = NocOrange,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.releaseNotes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(
                            text = state.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        )
                    }
                }

                if (state.sha256.isNotBlank()) {
                    Text(
                        text = "SHA-256 verified release: ${state.sha256.take(16)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = NocGreen
                    )
                }

                when (state.phase) {
                    AppUpdatePhase.DOWNLOADING -> {
                        val total = state.totalBytes
                        val downloaded = state.downloadedBytes
                        if (total > 0L) {
                            val pct = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { pct },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Downloading… ${(pct * 100).toInt()}% (${formatBytes(downloaded)} / ${formatBytes(total)})",
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "Downloading… ${formatBytes(downloaded)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    AppUpdatePhase.VERIFYING -> {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Verifying APK signature & SHA-256…",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    AppUpdatePhase.NEEDS_PERMISSION -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = NocAmber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, NocAmber.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = "Allow 'Install unknown apps' for Cristalina Advance in Android Settings, then return to finish installing.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    AppUpdatePhase.READY_TO_INSTALL -> {
                        Text(
                            text = "APK verified and ready. Tap Install if Android installer didn't open.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NocGreen
                        )
                    }
                    AppUpdatePhase.ERROR -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = NocRed.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, NocRed.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = state.errorMessage ?: "Update failed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = NocRed,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (state.phase) {
                AppUpdatePhase.DOWNLOADING, AppUpdatePhase.VERIFYING -> {
                    Button(
                        onClick = {},
                        enabled = false
                    ) {
                        Text("Updating…")
                    }
                }
                AppUpdatePhase.NEEDS_PERMISSION -> {
                    Button(
                        onClick = onRequestInstallPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = NocOrange),
                        modifier = Modifier.testTag("allow_unknown_apps_button")
                    ) {
                        Text("Allow App Installs")
                    }
                }
                AppUpdatePhase.READY_TO_INSTALL -> {
                    Button(
                        onClick = onRetryInstall,
                        colors = ButtonDefaults.buttonColors(containerColor = NocOrange),
                        modifier = Modifier.testTag("install_apk_button")
                    ) {
                        Text("Install APK")
                    }
                }
                else -> {
                    Button(
                        onClick = onStartUpdate,
                        colors = ButtonDefaults.buttonColors(containerColor = NocOrange),
                        modifier = Modifier.testTag("update_now_button")
                    ) {
                        Text(if (state.phase == AppUpdatePhase.ERROR) "Retry Update" else "Update Now")
                    }
                }
            }
        },
        dismissButton = {
            if (!state.forceUpdate && state.phase != AppUpdatePhase.DOWNLOADING) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("update_later_button")
                ) {
                    Text("Later")
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenshotPreviewSheet(
    item: DownloadedFileItem,
    bitmap: Bitmap?,
    onDismiss: () -> Unit,
    onOpen: (DownloadedFileItem) -> Unit,
    onShare: (DownloadedFileItem) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Screenshot Saved",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${item.fileName} (${formatBytes(item.sizeBytes)}) • Saved to Downloads/CristalinaNOC",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (bitmap != null && !bitmap.isRecycled) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Captured screenshot preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onOpen(item)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("screenshot_open_button")
                ) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open")
                }
                Button(
                    onClick = {
                        onShare(item)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("screenshot_share_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = NocOrange)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share")
                }
            }
        }
    }
}

@Composable
fun SupportUrlDialog(
    currentUrl: String,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    var urlInput by remember(currentUrl) { mutableStateOf(currentUrl) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Open Realtime Support Web",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Opens in the same shared browser session & cookie store as Cristalina and CSMS.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("Support Portal URL") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("support_url_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onOpenUrl(urlInput) },
                colors = ButtonDefaults.buttonColors(containerColor = NocOrange),
                modifier = Modifier.testTag("support_url_open_button")
            ) {
                Text("Open")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun AlertHistoryCard(
    alert: NocAlertItem,
    onClick: () -> Unit
) {
    val badgeColor: Color = when (alert.category) {
        "CRITICAL", "OVERDUE" -> NocRed
        "NEW" -> NocOrange
        "TEST" -> NocGreen
        else -> NocBlue
    }
    val icon: ImageVector = when (alert.category) {
        "CRITICAL", "OVERDUE" -> Icons.Filled.Warning
        "TEST" -> Icons.Filled.CheckCircle
        else -> Icons.Filled.Bolt
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = alert.category,
                tint = badgeColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = alert.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = alert.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val timeAgo = DateUtils.getRelativeTimeSpanString(
                    alert.timestamp,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS
                )
                Text(
                    text = if (alert.ticketId.isNotBlank()) "Ticket ${alert.ticketId} • $timeAgo" else "$timeAgo",
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
