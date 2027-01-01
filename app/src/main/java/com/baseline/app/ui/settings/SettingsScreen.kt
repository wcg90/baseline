package com.baseline.app.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baseline.app.data.bridge.ExternalBridgeFreshness
import com.baseline.app.data.health.HealthConnectAvailability
import com.baseline.app.data.health.HealthConnectManager
import com.baseline.app.data.health.MovementRhythmHelper
import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.data.preferences.ExternalSource
import com.baseline.app.data.preferences.GeminiModelOption
import com.baseline.app.data.preferences.KnownHealthSources
import com.baseline.app.data.preferences.MetricSourceCategory
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.ui.theme.RecoveryModerate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val syncTimestampFmt = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US)
private val alcoholDateFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var editingCategory by remember { mutableStateOf<MetricSourceCategory?>(null) }
    var showHabitsDialog by remember { mutableStateOf(false) }
    var showAlcoholDatePicker by remember { mutableStateOf(false) }
    var showCalendarPickerDialog by remember { mutableStateOf(false) }
    var showWorkdayKeywordsDialog by remember { mutableStateOf(false) }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onCalendarPermissionResult(granted)
    }

    val hcPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract(),
    ) {
        viewModel.refreshStatus(context)
        viewModel.runManualBackfillResync()
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshStatus(context)
    }

    // Two independent read-only OpenDocument pickers (works with local storage and Google Drive)
    val valencePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.linkExternalBackup(ExternalSource.VALENCE, uri)
    }

    val regimenPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.linkExternalBackup(ExternalSource.REGIMEN, uri)
    }

    val autoBackupCreator = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) viewModel.configureAutoBackup(uri)
    }

    val restoreBackupPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.restoreBackup(uri)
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

                    if (state.healthConnectStatus.availability == HealthConnectAvailability.AVAILABLE) {
                        val vitalsGranted = (if (state.healthConnectStatus.hasSpo2Permission) 1 else 0) +
                            (if (state.healthConnectStatus.hasRespRatePermission) 1 else 0)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Optional overnight vitals (SpO2 & Resp Rate): $vitalsGranted/2",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (vitalsGranted < 2) {
                                TextButton(
                                    onClick = {
                                        hcPermissionLauncher.launch(HealthConnectManager.OPTIONAL_VITALS_PERMISSIONS)
                                    },
                                ) {
                                    Text("Grant Vitals")
                                }
                            }
                        }
                    }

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

        // Connected Apps (Read-Only SAF Bridge)
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Connected Apps (Read-Only)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Link Valence or Regimen auto-backup JSON files via SAF (local or Google Drive).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    val nowMs = System.currentTimeMillis()
                    ExternalSourceRow(
                        source = ExternalSource.VALENCE,
                        linked = state.preferences.isLinked(ExternalSource.VALENCE),
                        displayName = state.preferences.displayNameFor(ExternalSource.VALENCE),
                        lastImportedMs = state.preferences.lastImportedFor(ExternalSource.VALENCE),
                        staleDays = ExternalBridgeFreshness.staleDaysIfStale(
                            state.preferences.lastImportedFor(ExternalSource.VALENCE),
                            nowMs,
                        ),
                        permissionLost = state.preferences.permissionLostFor(ExternalSource.VALENCE),
                        isBusy = state.bridge.busySource == ExternalSource.VALENCE,
                        errorMessage = state.bridge.errors[ExternalSource.VALENCE],
                        statusMessage = state.bridge.messages[ExternalSource.VALENCE],
                        onPickFile = { valencePicker.launch(arrayOf("application/json", "*/*")) },
                        onRefresh = { viewModel.refreshExternalSource(ExternalSource.VALENCE) },
                        onDisconnect = { viewModel.disconnectExternalSource(ExternalSource.VALENCE) },
                    )

                    HorizontalDivider()

                    ExternalSourceRow(
                        source = ExternalSource.REGIMEN,
                        linked = state.preferences.isLinked(ExternalSource.REGIMEN),
                        displayName = state.preferences.displayNameFor(ExternalSource.REGIMEN),
                        lastImportedMs = state.preferences.lastImportedFor(ExternalSource.REGIMEN),
                        staleDays = ExternalBridgeFreshness.staleDaysIfStale(
                            state.preferences.lastImportedFor(ExternalSource.REGIMEN),
                            nowMs,
                        ),
                        permissionLost = state.preferences.permissionLostFor(ExternalSource.REGIMEN),
                        isBusy = state.bridge.busySource == ExternalSource.REGIMEN,
                        errorMessage = state.bridge.errors[ExternalSource.REGIMEN],
                        statusMessage = state.bridge.messages[ExternalSource.REGIMEN],
                        onPickFile = { regimenPicker.launch(arrayOf("application/json", "*/*")) },
                        onRefresh = { viewModel.refreshExternalSource(ExternalSource.REGIMEN) },
                        onDisconnect = { viewModel.disconnectExternalSource(ExternalSource.REGIMEN) },
                    )

                    if (state.preferences.isLinked(ExternalSource.REGIMEN) && state.regimenHabits.isNotEmpty()) {
                        val hiddenCount = state.regimenHabits.count { it.hiddenInImpacts }
                        TextButton(onClick = { showHabitsDialog = true }) {
                            Text(
                                if (hiddenCount > 0) {
                                    "Manage Habits in Impacts ($hiddenCount hidden)"
                                } else {
                                    "Manage Habits in Impacts"
                                },
                            )
                        }
                    }
                }
            }
        }

        // Workday Calendar (Local CalendarContract Sync)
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarMonth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("Workday Calendar", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Auto-detect workdays & PTO from local calendars",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = state.preferences.workdayCalendarEnabled && state.workday.hasPermission,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    if (state.workday.hasPermission) {
                                        viewModel.setWorkdayCalendarEnabled(true)
                                    } else {
                                        calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                                    }
                                } else {
                                    viewModel.setWorkdayCalendarEnabled(false)
                                }
                            },
                        )
                    }

                    if (state.workday.totalDays > 0) {
                        val lastSyncSuffix = state.preferences.workdayLastSyncEpochMs?.let { ms ->
                            val label = Instant.ofEpochMilli(ms)
                                .atZone(ZoneId.systemDefault())
                                .format(syncTimestampFmt)
                            " · synced $label"
                        }.orEmpty()
                        Text(
                            text = "${state.workday.workdaysCount} workdays, ${state.workday.daysOffCount} days off stored$lastSyncSuffix",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (state.preferences.workdayCalendarEnabled && state.workday.hasPermission) {
                        val selectedCalCount = state.preferences.workdayCalendarIds.size
                        val calSummary = if (selectedCalCount == 0) {
                            "All visible calendars"
                        } else {
                            "$selectedCalCount selected"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showCalendarPickerDialog = true }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Calendars to scan", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = calSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showWorkdayKeywordsDialog = true }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Matching keywords", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "Work: ${state.preferences.workdayMatchKeywords.ifBlank { "—" }} · Off: ${state.preferences.workdayExcludeKeywords.ifBlank { "—" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        OutlinedButton(
                            onClick = viewModel::syncWorkdaysNow,
                            enabled = !state.workday.isSyncing,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (state.workday.isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Syncing Calendar…")
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Sync Calendar Now")
                            }
                        }
                    }

                    state.workday.message?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    state.workday.error?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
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
                        OutlinedButton(
                            onClick = { viewModel.sendTestBrief(context) },
                            enabled = !state.isSendingTestBrief,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (state.isSendingTestBrief) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Sending Preview…")
                            } else {
                                Text("Send Test Brief")
                            }
                        }
                    }

                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Weekly Recap (Sundays)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Sunday morning summary of recovery, sleep & weight trend",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.preferences.weeklyRecapEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setWeeklyRecapEnabled(context, enabled)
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
                            Text("Health Alerts", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "High-priority alert when a vital deviates >2σ or BP hits Stage 2+",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.preferences.healthAlertsEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setHealthAlertsEnabled(context, enabled)
                            },
                        )
                    }
                }
            }
        }

        // Optional AI Morning Brief (Gemini REST API)
        item {
            GeminiApiKeySettingsCard(
                hasKey = state.hasGeminiApiKey,
                selectedModel = state.preferences.geminiModel,
                message = state.geminiKeyMessage,
                error = state.geminiKeyError,
                onSave = viewModel::saveGeminiApiKey,
                onClear = viewModel::clearGeminiApiKey,
                onSelectModel = viewModel::setGeminiModel,
            )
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

        // Targets & Logical-Day Cutoff
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Targets & Preferences", style = MaterialTheme.typography.titleMedium)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Weight Unit", style = MaterialTheme.typography.bodyMedium)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            WeightUnit.entries.forEachIndexed { index, unit ->
                                SegmentedButton(
                                    selected = state.preferences.weightUnit == unit,
                                    onClick = { viewModel.setWeightUnit(context, unit) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = WeightUnit.entries.size,
                                    ),
                                ) {
                                    Text(unit.label)
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Backfill History", style = MaterialTheme.typography.bodyMedium)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            BaselinePreferences.SUPPORTED_BACKFILL_DAYS.forEachIndexed { index, days ->
                                val label = if (days == 365) "1Y" else "${days}D"
                                SegmentedButton(
                                    selected = state.preferences.backfillDays == days,
                                    onClick = { viewModel.setBackfillDays(days) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = BaselinePreferences.SUPPORTED_BACKFILL_DAYS.size,
                                    ),
                                ) {
                                    Text(label)
                                }
                            }
                        }
                    }

                    HorizontalDivider()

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

                    HorizontalDivider()

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Active Hour Threshold", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Minimum steps per clock hour to count as active (hours with 5+ min of workouts always count).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MovementRhythmHelper.SUPPORTED_ACTIVE_HOUR_THRESHOLDS.forEach { threshold ->
                                FilterChip(
                                    selected = state.preferences.activeHourStepThreshold == threshold,
                                    onClick = { viewModel.setActiveHourStepThreshold(threshold) },
                                    label = { Text("$threshold steps") },
                                )
                            }
                        }
                    }

                    HorizontalDivider()

                    val configuredStart = state.preferences.alcoholTrackingStartDateIso
                        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    val autoStart = state.autoAlcoholStartDateIso
                        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    val alcoholStartLabel = when {
                        configuredStart != null -> configuredStart.format(alcoholDateFmt)
                        autoStart != null -> "Auto · ${autoStart.format(alcoholDateFmt)}"
                        else -> "Auto (first logged drink)"
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAlcoholDatePicker = true },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Alcohol Tracking Start", style = MaterialTheme.typography.bodyMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = alcoholStartLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Icon(
                                    imageVector = Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Text(
                            text = "Days on or after this date with no drinks logged count as 0; earlier days stay untracked.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Baseline Auto-Backup (SAF JSON)
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Save,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Baseline Auto-Backup", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Continuously writes baseline_backup.json to local storage or Google Drive after each sync.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    val backupSubtitle = when {
                        state.preferences.autoBackupPermissionLost ->
                            "Write permission lost — please re-link backup file"
                        state.preferences.isAutoBackupLinked() -> {
                            val name = state.preferences.autoBackupDisplayName ?: "baseline_backup.json"
                            val ts = state.preferences.autoBackupLastExportMs?.let {
                                " · ${
                                    Instant.ofEpochMilli(it)
                                        .atZone(ZoneId.systemDefault())
                                        .format(syncTimestampFmt)
                                }"
                            }.orEmpty()
                            "$name$ts"
                        }
                        else -> "Not configured"
                    }
                    Text(
                        text = backupSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.preferences.autoBackupPermissionLost) {
                            RecoveryModerate
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )

                    state.backup.error?.let { err ->
                        Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    } ?: state.backup.message?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!state.preferences.isAutoBackupLinked() || state.preferences.autoBackupPermissionLost) {
                            OutlinedButton(
                                onClick = { autoBackupCreator.launch("baseline_backup.json") },
                                enabled = !state.backup.isBusy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    if (state.preferences.autoBackupPermissionLost) {
                                        "Re-link Backup"
                                    } else {
                                        "Set Up Backup"
                                    },
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = viewModel::runAutoBackupNow,
                                enabled = !state.backup.isBusy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Back Up Now")
                            }
                        }
                        OutlinedButton(
                            onClick = { restoreBackupPicker.launch(arrayOf("application/json", "*/*")) },
                            enabled = !state.backup.isBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Restore Backup")
                        }
                    }

                    if (state.preferences.isAutoBackupLinked()) {
                        TextButton(
                            onClick = viewModel::disconnectAutoBackup,
                            enabled = !state.backup.isBusy,
                        ) {
                            Text("Disconnect Auto-Backup", color = MaterialTheme.colorScheme.error)
                        }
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
                        onClick = viewModel::runManualBackfillResync,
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
                            Text("Syncing ${state.preferences.backfillDays} days…")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Sync,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Re-Sync Last ${state.preferences.backfillDays} Days")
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

        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                ) {
                    FeedbackSupportContent(showHeaderTitle = true)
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

    if (showHabitsDialog) {
        AlertDialog(
            onDismissRequest = { showHabitsDialog = false },
            title = { Text("Habits in Impacts") },
            text = {
                Column {
                    state.regimenHabits.forEach { habit ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setHabitHidden(habit.habitId, !habit.hiddenInImpacts) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = !habit.hiddenInImpacts,
                                onCheckedChange = { visible ->
                                    viewModel.setHabitHidden(habit.habitId, !visible)
                                },
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(habit.name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHabitsDialog = false }) { Text("Done") }
            },
        )
    }

    if (showAlcoholDatePicker) {
        val currentConfigured = state.preferences.alcoholTrackingStartDateIso
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val fallbackAuto = state.autoAlcoholStartDateIso
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        AlcoholTrackingStartDateDialog(
            initialDate = currentConfigured ?: fallbackAuto ?: LocalDate.now(),
            hasCustomDate = currentConfigured != null,
            onDismiss = { showAlcoholDatePicker = false },
            onSelectDate = { selected ->
                viewModel.setAlcoholTrackingStartDate(selected.toString())
                showAlcoholDatePicker = false
            },
            onUseAuto = {
                viewModel.setAlcoholTrackingStartDate(null)
                showAlcoholDatePicker = false
            },
        )
    }

    if (showCalendarPickerDialog) {
        var selectedIds by remember(state.preferences.workdayCalendarIds) {
            mutableStateOf(state.preferences.workdayCalendarIds)
        }
        AlertDialog(
            onDismissRequest = { showCalendarPickerDialog = false },
            title = { Text("Calendars to scan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (selectedIds.isEmpty()) {
                            "All visible calendars are scanned."
                        } else {
                            "Only selected calendars are scanned."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.workday.deviceCalendars.isEmpty()) {
                        Text(
                            text = "No calendars found on this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    } else {
                        state.workday.deviceCalendars.forEach { cal ->
                            val isChecked = cal.id in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedIds = if (isChecked) {
                                            selectedIds - cal.id
                                        } else {
                                            selectedIds + cal.id
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        selectedIds = if (checked) {
                                            selectedIds + cal.id
                                        } else {
                                            selectedIds - cal.id
                                        }
                                    },
                                )
                                Spacer(Modifier.width(4.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cal.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                    )
                                    if (cal.accountName.isNotBlank()) {
                                        Text(
                                            text = cal.accountName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (selectedIds.isNotEmpty()) {
                        TextButton(
                            onClick = { selectedIds = emptySet() },
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text("All visible calendars")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setWorkdayCalendarIds(selectedIds)
                        showCalendarPickerDialog = false
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCalendarPickerDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showWorkdayKeywordsDialog) {
        var matchDraft by remember(state.preferences.workdayMatchKeywords) {
            mutableStateOf(state.preferences.workdayMatchKeywords)
        }
        var excludeDraft by remember(state.preferences.workdayExcludeKeywords) {
            mutableStateOf(state.preferences.workdayExcludeKeywords)
        }
        AlertDialog(
            onDismissRequest = { showWorkdayKeywordsDialog = false },
            title = { Text("Matching keywords") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Comma-separated whole-word phrases. Time-off keywords always override work events on the same day.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = matchDraft,
                        onValueChange = { matchDraft = it },
                        label = { Text("Work event keywords") },
                        placeholder = { Text(BaselinePreferences.DEFAULT_WORKDAY_MATCH_KEYWORDS) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = excludeDraft,
                        onValueChange = { excludeDraft = it },
                        label = { Text("Time-off / exclusion keywords") },
                        placeholder = { Text(BaselinePreferences.DEFAULT_WORKDAY_EXCLUDE_KEYWORDS) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setWorkdayKeywords(matchDraft, excludeDraft)
                        showWorkdayKeywordsDialog = false
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showWorkdayKeywordsDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlcoholTrackingStartDateDialog(
    initialDate: LocalDate,
    hasCustomDate: Boolean,
    onDismiss: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onUseAuto: () -> Unit,
) {
    val initialUtcMillis = remember(initialDate) {
        initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = datePickerState.selectedDateMillis
                    val selected = if (millis != null) {
                        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                    } else {
                        initialDate
                    }
                    onSelectDate(selected)
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (hasCustomDate) {
                    TextButton(onClick = onUseAuto) { Text("Use Auto") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    ) {
        DatePicker(state = datePickerState)
    }
}

@Composable
private fun ExternalSourceRow(
    source: ExternalSource,
    linked: Boolean,
    displayName: String?,
    lastImportedMs: Long?,
    staleDays: Long?,
    permissionLost: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    statusMessage: String?,
    onPickFile: () -> Unit,
    onRefresh: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val isStale = linked && !permissionLost && staleDays != null
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(source.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                val subtitle = when {
                    permissionLost -> "Access revoked — please re-link file"
                    linked -> {
                        val file = displayName ?: source.fileHint
                        val ts = lastImportedMs?.let {
                            " · ${
                                Instant.ofEpochMilli(it)
                                    .atZone(ZoneId.systemDefault())
                                    .format(syncTimestampFmt)
                            }"
                        }.orEmpty()
                        "$file$ts"
                    }
                    else -> "Not linked (${source.fileHint})"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (permissionLost) RecoveryModerate else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isStale) {
                    Text(
                        text = "Backup is $staleDays days old — open ${source.label} or tap Refresh Now",
                        style = MaterialTheme.typography.labelSmall,
                        color = RecoveryModerate,
                    )
                }
            }
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else if (permissionLost) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = "Re-link required",
                    tint = RecoveryModerate,
                )
            } else if (isStale) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = "Backup stale",
                    tint = RecoveryModerate,
                )
            } else if (linked) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "Linked",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        if (errorMessage != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        } else if (statusMessage != null) {
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!linked || permissionLost) {
                OutlinedButton(
                    onClick = onPickFile,
                    enabled = !isBusy,
                ) {
                    Text(if (permissionLost) "Re-link file" else "Link JSON")
                }
            } else {
                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !isBusy,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Refresh Now")
                }
                TextButton(
                    onClick = onPickFile,
                    enabled = !isBusy,
                ) {
                    Text("Change")
                }
            }
            if (linked) {
                TextButton(
                    onClick = onDisconnect,
                    enabled = !isBusy,
                ) {
                    Text("Disconnect", color = MaterialTheme.colorScheme.error)
                }
            }
        }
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

@Composable
private fun GeminiApiKeySettingsCard(
    hasKey: Boolean,
    selectedModel: GeminiModelOption,
    message: String?,
    error: String?,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onSelectModel: (GeminiModelOption) -> Unit,
) {
    var keyDraft by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var showModelDialog by remember { mutableStateOf(false) }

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("AI Morning Brief (Optional)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (hasKey) {
                                "Configured · Encrypted on device"
                            } else {
                                "Not configured · Offline deterministic brief only"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (hasKey) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                if (hasKey) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "Gemini API key configured",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Text(
                text = "Sends a compact 7–14d summary once daily to Gemini (store=false, zero retention). Your key is encrypted with Android Keystore, excluded from backups, and manual CSV export remains unchanged.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it },
                label = { Text("Gemini API Key") },
                placeholder = { Text(if (hasKey) "Enter new key to replace" else "AIza...") },
                singleLine = true,
                visualTransformation = if (showKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            imageVector = if (showKey) {
                                Icons.Outlined.VisibilityOff
                            } else {
                                Icons.Outlined.Visibility
                            },
                            contentDescription = if (showKey) "Hide API key" else "Show API key",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            error?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } ?: message?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        onSave(keyDraft)
                        if (keyDraft.isNotBlank()) {
                            keyDraft = ""
                            showKey = false
                        }
                    },
                    enabled = keyDraft.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Save")
                }
                OutlinedButton(
                    onClick = {
                        keyDraft = ""
                        showKey = false
                        onClear()
                    },
                    enabled = hasKey || keyDraft.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Clear")
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showModelDialog = true }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Gemini Model", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "${selectedModel.label} · ${selectedModel.subtitle}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = "Choose Gemini model",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showModelDialog) {
        AlertDialog(
            onDismissRequest = { showModelDialog = false },
            title = { Text("Gemini Model") },
            text = {
                Column {
                    GeminiModelOption.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectModel(option)
                                    showModelDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = option == selectedModel,
                                onClick = {
                                    onSelectModel(option)
                                    showModelDialog = false
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(option.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = option.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModelDialog = false }) { Text("Close") }
            },
        )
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
