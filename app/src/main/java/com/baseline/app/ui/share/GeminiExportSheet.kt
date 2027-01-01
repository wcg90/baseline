package com.baseline.app.ui.share

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.WeightUnit
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDateFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiExportBottomSheet(
    allDays: List<DailyMetricSnapshot>,
    externalContext: ExternalCsvContext = ExternalCsvContext(),
    weightUnit: WeightUnit = WeightUnit.LBS,
    impactsSummaryLines: List<String> = emptyList(),
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedRange by remember { mutableStateOf(GeminiExportRange.D30) }
    var selectedPreset by remember { mutableStateOf(GeminiPromptPreset.GENERAL) }
    val slice = remember(allDays, selectedRange) {
        allDays.sortedBy { it.date }.takeLast(selectedRange.days)
    }
    val hasBpData = remember(allDays) {
        allDays.any { it.bpSystolicAvg != null && it.bpDiastolicAvg != null }
    }
    val payload = remember(slice, selectedRange, selectedPreset, externalContext, weightUnit, impactsSummaryLines) {
        if (slice.isNotEmpty()) {
            GeminiShareLauncher.buildCsvPrompt(
                days = slice,
                range = selectedRange,
                externalContext = externalContext,
                preset = selectedPreset,
                weightUnit = weightUnit,
                impactsSummaryLines = impactsSummaryLines,
            )
        } else {
            null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Analyze & Export",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "Share a tailored prompt + CSV to Gemini, or export an offline clinician BP PDF report.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GeminiPromptPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = selectedPreset == preset,
                        onClick = { selectedPreset = preset },
                        label = { Text(preset.label, maxLines = 1) },
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                GeminiExportRange.entries.forEachIndexed { index, range ->
                    SegmentedButton(
                        selected = selectedRange == range,
                        onClick = { selectedRange = range },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = GeminiExportRange.entries.size,
                        ),
                    ) {
                        Text(range.label, maxLines = 1)
                    }
                }
            }

            val extrasLabel = buildList {
                if (externalContext.valenceLinked) add("Valence mood")
                if (externalContext.regimenLinked) add("Regimen habits")
                if (externalContext.workdayLinked) add("Workdays")
            }.joinToString(" + ")

            val meta = if (slice.isEmpty()) {
                "No synced days yet — grant Health Connect permissions and sync first."
            } else {
                val span = "${slice.first().date.format(shortDateFmt)}–${slice.last().date.format(shortDateFmt)}"
                val lines = payload?.lineSequence()?.count() ?: 0
                val base = "${slice.size} days · $span · $lines lines"
                if (extrasLabel.isNotEmpty()) "$base · incl. $extrasLabel" else base
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (payload != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                ) {
                    SelectionContainer {
                        Text(
                            text = payload,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { payload?.let { GeminiShareLauncher.copyOrToast(context, it) } },
                    enabled = payload != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }
                Button(
                    onClick = {
                        payload?.let {
                            GeminiShareLauncher.launchOrToast(context, it)
                            onDismiss()
                        }
                    },
                    enabled = payload != null,
                    modifier = Modifier.weight(1.3f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Open in Gemini")
                }
            }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        DoctorBpReportGenerator.generateAndShare(
                            context = context,
                            allDays = allDays,
                            windowDays = selectedRange.days.coerceAtMost(90),
                            weightUnit = weightUnit,
                        )
                    }
                },
                enabled = hasBpData,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PictureAsPdf,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(if (hasBpData) "Share Doctor BP PDF Report" else "Doctor BP PDF (No BP data yet)")
            }
        }
    }
}
