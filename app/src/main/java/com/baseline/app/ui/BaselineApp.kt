package com.baseline.app.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.baseline.app.di.AppContainer
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.TrendSection
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.AlcoholTrackingPolicy
import com.baseline.app.domain.scoring.ImpactsCalculator
import com.baseline.app.ui.impacts.ImpactsScreen
import com.baseline.app.ui.impacts.ImpactsViewModel
import com.baseline.app.ui.navigation.AppDestination
import com.baseline.app.ui.settings.SettingsScreen
import com.baseline.app.ui.settings.SettingsViewModel
import com.baseline.app.ui.share.ExternalCsvContext
import com.baseline.app.ui.share.GeminiExportBottomSheet
import com.baseline.app.ui.today.TodayScreen
import com.baseline.app.ui.today.TodayViewModel
import com.baseline.app.ui.trends.TrendsScreen
import com.baseline.app.ui.trends.TrendsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BaselineApp(
    container: AppContainer,
    requestedTab: String? = null,
    onConsumedRequestedTab: () -> Unit = {},
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = AppDestination.fromRoute(backStackEntry?.destination?.route)
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    var showGeminiSheet by remember { mutableStateOf(false) }
    var geminiExportDays by remember { mutableStateOf<List<DailyMetricSnapshot>>(emptyList()) }
    var geminiExternalContext by remember { mutableStateOf(ExternalCsvContext()) }
    var geminiWeightUnit by remember { mutableStateOf(WeightUnit.LBS) }
    var geminiImpactsLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingTrendSection by remember { mutableStateOf<TrendSection?>(null) }

    val navigateToTab: (AppDestination) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(requestedTab) {
        val tab = requestedTab ?: return@LaunchedEffect
        val destination = AppDestination.bottomTabs.firstOrNull { it.route == tab }
        if (destination != null) {
            navigateToTab(destination)
        }
        onConsumedRequestedTab()
    }

    val enterEffectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val exitEffectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (currentDestination == AppDestination.Today) {
                            "Baseline"
                        } else {
                            currentDestination.label
                        },
                    )
                },
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    if (currentDestination == AppDestination.Settings) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                            )
                        }
                    }
                },
                actions = {
                    if (currentDestination != AppDestination.Settings) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val prefs = container.preferencesRepository.preferencesFlow.first()
                                    val days = container.baselineRepository.getAllDays()
                                    val valenceLinked = prefs.isLinked(
                                        com.baseline.app.data.preferences.ExternalSource.VALENCE,
                                    )
                                    val regimenLinked = prefs.isLinked(
                                        com.baseline.app.data.preferences.ExternalSource.REGIMEN,
                                    )
                                    val moodsByDate = if (valenceLinked) {
                                        container.externalBridgeRepository.getAllMood()
                                            .associateBy { it.dateIso }
                                    } else {
                                        emptyMap()
                                    }
                                    val habits = if (regimenLinked) {
                                        container.externalBridgeRepository.getAllHabitMeta()
                                    } else {
                                        emptyList()
                                    }
                                    val habitLogsByDate = if (regimenLinked) {
                                        container.externalBridgeRepository.getAllHabitDaily()
                                            .groupBy { it.dateIso }
                                    } else {
                                        emptyMap()
                                    }
                                    val exportDate = prefs.regimenLastImportedExportMs?.let {
                                        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
                                    }
                                    val effectiveAlcoholStartDate = AlcoholTrackingPolicy.resolveStartDate(
                                        allDays = days,
                                        configuredStartDateIso = prefs.alcoholTrackingStartDateIso,
                                    )
                                    val workdaysByDate = container.workdayRepository.getWorkdayFlagsByDate()
                                    val workdayLinked = workdaysByDate.isNotEmpty()
                                    val impactGroups = ImpactsCalculator.analyze(
                                        days = days,
                                        sleepTargetMinutes = prefs.sleepTargetMinutes,
                                        alcoholTrackingStartDate = effectiveAlcoholStartDate,
                                        workdaysByDate = workdaysByDate,
                                    )
                                    val summaryLines = impactGroups.flatMap { group ->
                                        group.buckets.filter { !it.isBaseline && it.isReady && it.deltaRecovery != null }
                                            .map { b ->
                                                val sign = if ((b.deltaRecovery ?: 0.0) >= 0.0) "+" else ""
                                                "${group.category.title} (${b.label}, n=${b.sampleCount}): " +
                                                    "${sign}${Math.round(b.deltaRecovery ?: 0.0)}% next-day recovery (${b.confidence.label})"
                                            }
                                    }
                                    geminiExportDays = days
                                    geminiWeightUnit = prefs.weightUnit
                                    geminiImpactsLines = summaryLines
                                    geminiExternalContext = ExternalCsvContext(
                                        valenceLinked = valenceLinked,
                                        moodsByDate = moodsByDate,
                                        regimenLinked = regimenLinked,
                                        habits = habits,
                                        habitLogsByDate = habitLogsByDate,
                                        regimenExportDate = exportDate,
                                        alcoholTrackingStartDate = effectiveAlcoholStartDate,
                                        workdayLinked = workdayLinked,
                                        workdaysByDate = workdaysByDate,
                                    )
                                    showGeminiSheet = true
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = "Analyze in Gemini",
                            )
                        }
                        IconButton(
                            onClick = {
                                navController.navigate(AppDestination.Settings.route) {
                                    launchSingleTop = true
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Settings",
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (currentDestination != AppDestination.Settings) {
                NavigationBar {
                    AppDestination.bottomTabs.forEach { tab ->
                        val selected = currentDestination == tab
                        val iconVector = if (selected) tab.selectedIcon else tab.unselectedIcon
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTab(tab) },
                            icon = {
                                iconVector?.let { icon ->
                                    Icon(imageVector = icon, contentDescription = tab.label)
                                }
                            },
                            label = { Text(text = tab.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            NavHost(
                navController = navController,
                startDestination = AppDestination.Today.route,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp),
                enterTransition = { fadeIn(animationSpec = enterEffectsSpec) },
                exitTransition = { fadeOut(animationSpec = exitEffectsSpec) },
                popEnterTransition = { fadeIn(animationSpec = enterEffectsSpec) },
                popExitTransition = { fadeOut(animationSpec = exitEffectsSpec) },
            ) {
                composable(AppDestination.Today.route) {
                    val vm: TodayViewModel = viewModel(factory = container.viewModelFactory)
                    TodayScreen(
                        viewModel = vm,
                        onOpenSettings = {
                            navController.navigate(AppDestination.Settings.route) {
                                launchSingleTop = true
                            }
                        },
                        onOpenTrends = { section ->
                            pendingTrendSection = section
                            navigateToTab(AppDestination.Trends)
                        },
                        onOpenImpacts = {
                            navigateToTab(AppDestination.Impacts)
                        },
                    )
                }
                composable(AppDestination.Trends.route) {
                    val vm: TrendsViewModel = viewModel(factory = container.viewModelFactory)
                    TrendsScreen(
                        viewModel = vm,
                        requestedSection = pendingTrendSection,
                        onConsumedRequestedSection = { pendingTrendSection = null },
                    )
                }
                composable(AppDestination.Impacts.route) {
                    val vm: ImpactsViewModel = viewModel(factory = container.viewModelFactory)
                    ImpactsScreen(
                        viewModel = vm,
                        onOpenSettings = {
                            navController.navigate(AppDestination.Settings.route) {
                                launchSingleTop = true
                            }
                        },
                    )
                }
                composable(AppDestination.Settings.route) {
                    val vm: SettingsViewModel = viewModel(factory = container.viewModelFactory)
                    SettingsScreen(viewModel = vm)
                }
            }
        }
    }

    if (showGeminiSheet) {
        GeminiExportBottomSheet(
            allDays = geminiExportDays,
            externalContext = geminiExternalContext,
            weightUnit = geminiWeightUnit,
            impactsSummaryLines = geminiImpactsLines,
            onDismiss = { showGeminiSheet = false },
        )
    }
}
