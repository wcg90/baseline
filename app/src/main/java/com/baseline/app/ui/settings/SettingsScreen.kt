package com.baseline.app.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baseline.app.data.health.HealthConnectAvailability
import com.baseline.app.data.health.HealthConnectManager
import com.baseline.app.data.preferences.KnownHealthSources
import com.baseline.app.data.preferences.MetricSourceCategory
import com.baseline.app.domain.UnitConverter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val syncTimestampFmt = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US)

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var editingCategory by remember { mutableStateOf<MetricSourceCategory?>(null) }

    val hcPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract(),
    ) {
        viewModel.refreshStatus(context)
        viewModel.runManual90DayResync()
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshStatus(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Health Connect Status & Permissions
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Health Connect", style = MaterialTheme.typography.titleMedium)
                        if (state.healthConnectStatus.allCoreGranted) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "All core permissions granted",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    val availabilityLabel = when (state.healthConnectStatus.availability) {
                        HealthConnectAvailability.AVAILABLE ->
                            "${state.healthConnectStatus.coreGrantedCount}/${state.healthConnectStatus.coreTotalCount} core read permissions granted"
                        HealthConnectAvailability.PROVIDER_UPDATE_REQUIRED ->
                            "Health Connect update required"
                        HealthConnectAvailability.UNAVAILABLE ->
                            "Health Connect is unavailable on this device"
                    }
                    Text(
                        text = availabilityLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.openPermissionsOrSettings(context) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Manage Permissions")
                        }
                        if (state.healthConnectStatus.availability == HealthConnectAvailability.AVAILABLE &&
                            !state.healthConnectStatus.allCoreGranted
                        ) {
                            OutlinedButton(
                                onClick = {
                                    hcPermissionLauncher.launch(HealthConnectManager.allRequestedPermissions())
                                },
                            ) {
                                Text("Grant")
                            }
                        }
                    }
                }
            }
        }

        // Morning Brief Notification
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("Morning Brief", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Once daily after overnight sleep lands",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = state.preferences.morningBriefEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setMorningBriefEnabled(context, enabled)
                            },
                        )
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Notification Permission", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = if (state.hasNotificationPermission) {
                                    "Allowed"
                                } else {
                                    "Required on Android 13+ for Morning Brief"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.hasNotificationPermission) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "Notifications granted",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            OutlinedButton(
                                onClick = {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                },
                            ) {
                                Text("Grant")
                            }
                        }
                    }

                    if (state.preferences.morningBriefEnabled) {
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Background Health Sync", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = if (state.healthConnectStatus.hasBackgroundPermission) {
                                        "Allowed — checks overnight sleep in background"
                                    } else {
                                        "Allow background reads so Morning Brief arrives on time"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (state.healthConnectStatus.hasBackgroundPermission) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = "Background read granted",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            } else if (state.healthConnectStatus.availability == HealthConnectAvailability.AVAILABLE) {
                                OutlinedButton(
                                    onClick = {
                                        hcPermissionLauncher.launch(
                                            setOf(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND),
                                        )
                                    },
                                ) {
                                    Text("Grant")
                                }
                            }
                        }
                        HorizontalDivider()
                        StepperRow(
                            label = "Window Start",
                            valueText = formatHour(state.preferences.morningBriefWindowStartHour),
                            canDecrement = state.preferences.morningBriefWindowStartHour > 4,
                            canIncrement = state.preferences.morningBriefWindowStartHour <
                                state.preferences.morningBriefWindowEndHour - 1,
                            onDecrement = {
                                viewModel.setMorningBriefWindow(
                                    state.preferences.morningBriefWindowStartHour - 1,
                                    state.preferences.morningBriefWindowEndHour,
                                )
                            },
                            onIncrement = {
                                viewModel.setMorningBriefWindow(
                                    state.preferences.morningBriefWindowStartHour + 1,
                                    state.preferences.morningBriefWindowEndHour,
                                )
                            },
                        )
                        StepperRow(
                            label = "Window End",
                            valueText = formatHour(state.preferences.morningBriefWindowEndHour),
                            canDecrement = state.preferences.morningBriefWindowEndHour >
                                state.preferences.morningBriefWindowStartHour + 1,
                            canIncrement = state.preferences.morningBriefWindowEndHour < 18,
                            onDecrement = {
                                viewModel.setMorningBriefWindow(
                                    state.preferences.morningBriefWindowStartHour,
                                    state.preferences.morningBriefWindowEndHour - 1,
                                )
                            },
                            onIncrement = {
                                viewModel.setMorningBriefWindow(
                                    state.preferences.morningBriefWindowStartHour,
                                    state.preferences.morningBriefWindowEndHour + 1,
                                )
                            },
                        )
                        state.preferences.lastBriefSentDateIso?.let { dateIso ->
                            Text(
                                text = "Last sent: $dateIso",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Per-Metric Source Priority
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    Text(
                        text = "Source Priority",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                    MetricSourceCategory.entries.forEachIndexed { idx, category ->
                        val selectedPkg = state.preferences.preferredPackageFor(category)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingCategory = category }
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(category.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = selectedPkg?.let(KnownHealthSources::friendlyName)
                                        ?: "Auto / Aggregate",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (idx < MetricSourceCategory.entries.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 18.dp))
                        }
                    }
                }
            }
        }

        // Targets & Logical-Day Cutoff (using clean steppers)
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Targets & Day Boundary", style = MaterialTheme.typography.titleMedium)

                    StepperRow(
                        label = "Sleep Target",
                        valueText = UnitConverter.formatDurationMinutes(state.preferences.sleepTargetMinutes),
                        canDecrement = state.preferences.sleepTargetMinutes > 360,
                        canIncrement = state.preferences.sleepTargetMinutes < 600,
                        onDecrement = {
                            viewModel.setSleepTargetMinutes(state.preferences.sleepTargetMinutes - 15)
                        },
                        onIncrement = {
                            viewModel.setSleepTargetMinutes(state.preferences.sleepTargetMinutes + 15)
                        },
                    )

                    HorizontalDivider()

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StepperRow(
                            label = "Logical-Day Cutoff",
                            valueText = formatHour(state.preferences.dayCutoffHour),
                            canDecrement = state.preferences.dayCutoffHour > 0,
                            canIncrement = state.preferences.dayCutoffHour < 6,
                            onDecrement = {
                                viewModel.setDayCutoffHour(state.preferences.dayCutoffHour - 1)
                            },
                            onIncrement = {
                                viewModel.setDayCutoffHour(state.preferences.dayCutoffHour + 1)
                            },
                        )
                        Text(
                            text = "Records before this hour count toward the previous day.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Sync Controls
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Data Sync", style = MaterialTheme.typography.titleMedium)
                    val lastSyncText = state.preferences.lastSyncEpochMs?.let { ts ->
                        "Last synced ${
                            Instant.ofEpochMilli(ts)
                                .atZone(ZoneId.systemDefault())
                                .format(syncTimestampFmt)
                        }"
                    } ?: "Not synced yet"
                    Text(
                        text = lastSyncText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = viewModel::runManual90DayResync,
                        enabled = !state.isSyncing,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (state.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Syncing 90 days…")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Sync,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Re-Sync Last 90 Days")
                        }
                    }
                    state.statusMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    editingCategory?.let { category ->
        val discovered = state.preferences.discoveredSources[category].orEmpty()
        val options = buildList<String?> {
            add(null)
            addAll(discovered.sorted())
            val current = state.preferences.preferredPackageFor(category)
            if (current != null && current !in discovered) {
                add(current)
            }
        }
        val currentSelection = state.preferences.preferredPackageFor(category)
        AlertDialog(
            onDismissRequest = { editingCategory = null },
            title = { Text("${category.label} Source") },
            text = {
                Column {
                    options.forEach { pkg ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setSourcePriority(category, pkg)
                                    editingCategory = null
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = pkg == currentSelection,
                                onClick = {
                                    viewModel.setSourcePriority(category, pkg)
                                    editingCategory = null
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = pkg?.let(KnownHealthSources::friendlyName)
                                        ?: "Auto / Aggregate",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (pkg != null) {
                                    Text(
                                        text = pkg,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    if (discovered.isEmpty()) {
                        Text(
                            text = "Run a sync to discover installed Health Connect data sources (e.g. Withings, Fitbit).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingCategory = null }) {
                    Text("Close")
                }
            },
        )
    }
}

@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalIconButton(
                onClick = onDecrement,
                enabled = canDecrement,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Remove,
                    contentDescription = "Decrease $label",
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            FilledTonalIconButton(
                onClick = onIncrement,
                enabled = canIncrement,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "Increase $label",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun formatHour(hour: Int): String {
    return when {
        hour == 0 -> "12:00 AM"
        hour < 12 -> "$hour:00 AM"
        hour == 12 -> "12:00 PM"
        else -> "${hour - 12}:00 PM"
    }
}
