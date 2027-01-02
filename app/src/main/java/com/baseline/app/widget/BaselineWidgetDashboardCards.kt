package com.baseline.app.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.baseline.app.domain.UnitConverter
import com.baseline.app.ui.theme.BodyFatAmber
import com.baseline.app.ui.theme.RecoveryOptimal
import com.baseline.app.ui.theme.SleepIndigo
import com.baseline.app.ui.theme.StrainBlue
import com.baseline.app.ui.theme.WeightTeal

@Composable
internal fun DashboardBands(
    snapshot: BaselineWidgetSnapshot,
    plan: WidgetLayoutPlan,
    statusLabel: String,
    accentColor: ColorProvider,
    trendsActionProvider: @Composable () -> Action = { trendsIntentAction() },
) {
    // Wrapped in a single Column with at most 8 direct children (<= 10 cap).
    // Note: Parent root Column has only 2 direct children (Header + this content).
    Column(modifier = GlanceModifier.fillMaxSize()) {
        // Band 1: Hero Row (Recovery + Strain) — wrap natural height so 4-line cards never clip.
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Box(modifier = GlanceModifier.defaultWeight().padding(end = 3.dp)) {
                DashboardRecoveryCard(snapshot, statusLabel, accentColor, GlanceModifier.fillMaxWidth())
            }
            Box(modifier = GlanceModifier.defaultWeight().padding(start = 3.dp)) {
                DashboardStrainCard(snapshot, GlanceModifier.fillMaxWidth())
            }
        }

        // Band 2: Sleep + Activity Row
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 6.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 3.dp)) {
                DashboardSleepCard(snapshot, GlanceModifier.fillMaxSize())
            }
            Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 3.dp)) {
                DashboardActivityCard(snapshot, GlanceModifier.fillMaxSize())
            }
        }

        // Band 3 (5x4+): EWMA Weight + Blood Pressure Row
        if (plan.showBodyAndBpRow) {
            Row(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 6.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 3.dp)) {
                    DashboardWeightCard(snapshot, GlanceModifier.fillMaxSize())
                }
                Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 3.dp)) {
                    DashboardBloodPressureCard(snapshot, GlanceModifier.fillMaxSize())
                }
            }
        }

        // Band 4 (5x4+): Health Monitor Strip
        if (plan.showHealthMonitorStrip) {
            Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp)) {
                HealthMonitorStripCard(
                    items = snapshot.healthMonitor,
                    maxPills = plan.maxMonitorPills,
                )
            }
        }

        // Band 5 (5x5+): Sleep Architecture & Consistency Card
        if (plan.showSleepDetailsCard) {
            Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp)) {
                SleepArchitectureCard(snapshot)
            }
        }

        // Band 6 (5x6+): Smart 2-card row (Nutrition/BodyComp + Respiratory/BP AM-PM & 7d Workouts)
        if (plan.showVitalsAndNutritionRow) {
            Row(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 6.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 3.dp)) {
                    if (snapshot.showNutrition) {
                        NutritionCard(snapshot, GlanceModifier.fillMaxSize())
                    } else {
                        BodyCompCard(snapshot, GlanceModifier.fillMaxSize())
                    }
                }
                Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 3.dp)) {
                    if (snapshot.hasRespiratoryVitals) {
                        RespiratoryVitalsCard(snapshot, GlanceModifier.fillMaxSize())
                    } else {
                        BpAndWorkoutsCard(snapshot, GlanceModifier.fillMaxSize())
                    }
                }
            }
        }

        // Band 7 (5x7+): 7-Day Recovery & Sleep Trend Card
        if (plan.showSevenDayRecoveryCard) {
            Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 6.dp)) {
                SevenDayRecoveryCard(snapshot, trendsActionProvider)
            }
        }

        // Band 8 (5x8+ / Full Screen): 7-Day Activity & Steps Trend Card
        if (plan.showSevenDayActivityCard) {
            Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 6.dp)) {
                SevenDayActivityCard(snapshot, trendsActionProvider)
            }
        }
    }
}

@Composable
internal fun DashboardRecoveryCard(
    snapshot: BaselineWidgetSnapshot,
    statusLabel: String,
    accentColor: ColorProvider,
    modifier: GlanceModifier = GlanceModifier,
) {
    val valueText = if (snapshot.hasRecovery) "${snapshot.recoveryPct}%" else "—"
    val progress = if (snapshot.hasRecovery) (snapshot.recoveryPct / 100f).coerceIn(0f, 1f) else 0f
    Column(
        modifier = modifier.dashboardCardChrome(verticalPadding = 6.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "RECOVERY",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            StatusPill(
                label = if (!snapshot.hasRecovery && snapshot.warmupDaysRemaining > 0) {
                    "${snapshot.warmupDaysRemaining}d left"
                } else {
                    statusLabel
                },
                accentColor = accentColor,
                compact = false,
            )
        }
        Text(
            text = valueText,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp, bottom = 2.dp),
            style = TextStyle(
                color = accentColor,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        LinearProgressIndicator(
            progress = progress,
            modifier = GlanceModifier.fillMaxWidth().height(5.dp).cornerRadius(3.dp),
            color = accentColor,
            backgroundColor = GlanceTheme.colors.widgetBackground,
        )
        Text(
            text = "HRV ${snapshot.hrvDisplay} · RHR ${snapshot.rhrDisplay}",
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

private fun strainIntensityLabel(strainScore: Int): String = when {
    strainScore < 30 -> "Light"
    strainScore < 60 -> "Moderate"
    strainScore < 80 -> "High"
    else -> "Peak"
}

@Composable
private fun DashboardStrainCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    val strainColor = ColorProvider(StrainBlue)
    val valueColor = if (snapshot.hasStrain) strainColor else GlanceTheme.colors.onSurfaceVariant
    val progress = if (snapshot.hasStrain) (snapshot.strainScore / 100f).coerceIn(0f, 1f) else 0f
    Column(
        modifier = modifier.dashboardCardChrome(verticalPadding = 6.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "STRAIN",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            if (snapshot.hasStrain) {
                StatusPill(
                    label = strainIntensityLabel(snapshot.strainScore),
                    accentColor = strainColor,
                    compact = false,
                )
            }
        }
        Text(
            text = snapshot.strainDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp, bottom = 2.dp),
            style = TextStyle(
                color = valueColor,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        LinearProgressIndicator(
            progress = progress,
            modifier = GlanceModifier.fillMaxWidth().height(5.dp).cornerRadius(3.dp),
            color = strainColor,
            backgroundColor = GlanceTheme.colors.widgetBackground,
        )
        Text(
            text = snapshot.strainTargetDisplay.ifBlank { snapshot.activeCaloriesDisplay },
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
internal fun DashboardSleepCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier.dashboardCardChrome(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "SLEEP",
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(SleepIndigo),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = snapshot.sleepDebtDisplay,
                maxLines = 1,
                style = TextStyle(
                    color = sleepDebtColor(snapshot.sleepDebtSeverity),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Text(
            text = snapshot.sleepDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.sleepWindowDisplay.ifBlank { "7d avg ${snapshot.sleepAvg7dDisplay}" },
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
internal fun DashboardActivityCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier.dashboardCardChrome(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "ACTIVITY",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = snapshot.activeCaloriesDisplay,
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(StrainBlue),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Row(
            modifier = GlanceModifier.padding(top = 2.dp),
            verticalAlignment = Alignment.Vertical.Bottom,
        ) {
            Text(
                text = snapshot.stepsDisplay,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            if (snapshot.stepsDisplay != "—" && !snapshot.stepsDisplay.endsWith("steps")) {
                Text(
                    text = "steps",
                    maxLines = 1,
                    modifier = GlanceModifier.padding(start = 3.dp, bottom = 2.dp),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }
        }
        val activitySubtitle = if (snapshot.activeHoursDisplay.isNotBlank()) {
            "${snapshot.activeHoursDisplay} · ${snapshot.workoutSummaryDisplay}"
        } else {
            snapshot.workoutSummaryDisplay
        }
        Text(
            text = activitySubtitle,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
internal fun DashboardWeightCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    val teal = ColorProvider(WeightTeal)
    Column(
        modifier = modifier.dashboardCardChrome(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "WEIGHT",
                maxLines = 1,
                style = TextStyle(
                    color = teal,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            StatusPill(
                label = snapshot.weeklyDeltaDisplay,
                accentColor = teal,
                compact = true,
            )
        }
        Text(
            text = snapshot.weightDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.weightSubDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
internal fun DashboardBloodPressureCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    val zoneColor = bpZoneColor(snapshot.bpZoneCode)
    Column(
        modifier = modifier.dashboardCardChrome(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "BLOOD PRESSURE",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            if (snapshot.bpZoneLabel.isNotBlank()) {
                StatusPill(
                    label = snapshot.bpZoneLabel,
                    accentColor = zoneColor,
                    compact = true,
                )
            }
        }
        Text(
            text = snapshot.bp7dDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = "7d (${snapshot.bpReadings7dLabel.substringBefore(' ')}) · 30d ${snapshot.bp30dDisplay}",
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
internal fun HealthMonitorStripCard(
    items: List<WidgetMonitorItem>,
    maxPills: Int,
) {
    val shown = items.take(maxPills.coerceAtLeast(1))
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .dashboardCardChrome(horizontalPadding = 8.dp),
    ) {
        Text(
            text = "HEALTH MONITOR",
            maxLines = 1,
            modifier = GlanceModifier.padding(start = 2.dp, bottom = 4.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
        if (shown.isEmpty()) {
            Text(
                text = "Syncing baseline vitals…",
                maxLines = 1,
                modifier = GlanceModifier.padding(start = 2.dp),
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                ),
            )
        } else {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                shown.forEach { item ->
                    val dotColor = flagColor(item.flagCode)
                    Box(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .padding(horizontal = 2.dp),
                    ) {
                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .cornerRadius(10.dp)
                                .background(GlanceTheme.colors.widgetBackground)
                                .padding(horizontal = 5.dp, vertical = 4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                                Box(
                                    modifier = GlanceModifier
                                        .size(6.dp)
                                        .cornerRadius(3.dp)
                                        .background(ColorProvider(dotColor)),
                                ) {}
                                Text(
                                    text = item.label,
                                    maxLines = 1,
                                    modifier = GlanceModifier.padding(start = 3.dp),
                                    style = TextStyle(
                                        color = ColorProvider(dotColor),
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                )
                            }
                            Text(
                                text = item.value,
                                maxLines = 1,
                                modifier = GlanceModifier.padding(top = 1.dp),
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurface,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                            Text(
                                text = item.delta,
                                maxLines = 1,
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = 8.sp,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepArchitectureCard(snapshot: BaselineWidgetSnapshot) {
    val stageBitmap = renderSleepStagesBarBitmap(
        deep = snapshot.sleepDeepMinutes,
        rem = snapshot.sleepRemMinutes,
        light = snapshot.sleepLightMinutes,
        awake = snapshot.sleepAwakeMinutes,
    )
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .dashboardCardChrome(),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(bottom = 5.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "SLEEP ARCHITECTURE",
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(SleepIndigo),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            if (snapshot.sleepEfficiencyDisplay.isNotBlank()) {
                Box(modifier = GlanceModifier.padding(end = 4.dp)) {
                    StatusPill(
                        label = snapshot.sleepEfficiencyDisplay,
                        accentColor = ColorProvider(SleepIndigo),
                        compact = true,
                    )
                }
            }
            if (snapshot.sleepConsistencyDisplay.isNotBlank()) {
                StatusPill(
                    label = snapshot.sleepConsistencyDisplay,
                    accentColor = GlanceTheme.colors.onSurface,
                    compact = true,
                )
            }
        }
        if (stageBitmap != null) {
            Image(
                provider = ImageProvider(stageBitmap),
                contentDescription = "Sleep stage distribution",
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier.fillMaxWidth().height(9.dp).cornerRadius(5.dp),
            )
        }
        val hasStages = (snapshot.sleepDeepMinutes + snapshot.sleepRemMinutes +
            snapshot.sleepLightMinutes + snapshot.sleepAwakeMinutes) > 0
        val detailLine = if (hasStages) {
            buildList {
                add("Deep ${UnitConverter.formatDurationMinutes(snapshot.sleepDeepMinutes)}")
                add("REM ${UnitConverter.formatDurationMinutes(snapshot.sleepRemMinutes)}")
                add("Light ${UnitConverter.formatDurationMinutes(snapshot.sleepLightMinutes)}")
                if (snapshot.sleepAwakeMinutes > 0) {
                    add("Awake ${UnitConverter.formatDurationMinutes(snapshot.sleepAwakeMinutes)}")
                }
                add("7d ${snapshot.sleepAvg7dDisplay}")
            }.joinToString(" · ")
        } else {
            "7d avg ${snapshot.sleepAvg7dDisplay} · ${snapshot.sleepDebtDisplay}"
        }
        Text(
            text = detailLine,
            maxLines = 2,
            modifier = GlanceModifier.padding(top = 4.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun NutritionCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier.dashboardCardChrome(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "NUTRITION",
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(BodyFatAmber),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            if (snapshot.caffeineDisplay != "—") {
                Text(
                    text = "Caff ${snapshot.caffeineDisplay}",
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 9.sp,
                    ),
                )
            }
        }
        Text(
            text = snapshot.nutritionCalDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.nutritionMacrosDisplay.ifBlank { "No macros logged" },
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun BodyCompCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    val teal = ColorProvider(WeightTeal)
    Column(
        modifier = modifier.dashboardCardChrome(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = "BODY COMPOSITION",
            maxLines = 1,
            style = TextStyle(
                color = teal,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.bodyCompDisplay.ifBlank { snapshot.weightDisplay },
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.weightSubDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun RespiratoryVitalsCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier.dashboardCardChrome(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = "RESPIRATORY & O₂",
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(RecoveryOptimal),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = "SpO₂ ${snapshot.spo2Display}",
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = "Resp ${snapshot.respRateDisplay}",
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun BpAndWorkoutsCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier.dashboardCardChrome(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = "BP AM/PM & 7D",
            maxLines = 1,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.bpAmPmDisplay.ifBlank { snapshot.workouts7dSummary },
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = if (snapshot.bpAmPmDisplay.isNotBlank()) snapshot.workouts7dSummary else "30d BP ${snapshot.bp30dDisplay}",
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}
