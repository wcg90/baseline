package com.baseline.app.ui.trends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baseline.app.data.ai.AiGenerationResult
import com.baseline.app.data.ai.AiInsightsPromptBuilder
import com.baseline.app.data.ai.AiInsightsRepository
import com.baseline.app.data.ai.GeminiApiKeyStore
import com.baseline.app.data.bridge.ExternalBridgeRepository
import com.baseline.app.data.calendar.WorkdayRepository
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.preferences.ExternalSource
import com.baseline.app.data.preferences.GeminiModelOption
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.domain.model.TrendsPeriodInsight
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.AlcoholTrackingPolicy
import com.baseline.app.domain.scoring.BpSummaryCalculator
import com.baseline.app.domain.scoring.BpTwoWindowSummary
import com.baseline.app.domain.scoring.BpWindowSummary
import com.baseline.app.domain.scoring.ImpactConfidence
import com.baseline.app.domain.scoring.ImpactsStats
import com.baseline.app.domain.scoring.PearsonCorrelationResult
import com.baseline.app.domain.scoring.SleepDebtCalculator
import com.baseline.app.ui.share.GeminiShareLauncher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

enum class TrendRange(val label: String, val days: Int) {
    D14("14D", 14),
    D30("30D", 30),
    D90("90D", 90),
    D180("180D", 180),
    Y1("1Y", 365),
}

enum class StrainChartMode(val label: String) {
    STRAIN("Strain"),
    STEPS("Steps"),
    CALORIES("Active kcal"),
    ACTIVE_HOURS("Active hrs"),
}

enum class CompareLagMode(val label: String, val lagDays: Int) {
    SAME_DAY("Same Day", 0),
    NEXT_DAY("Next Day (+1d)", 1),
}

enum class CompareMetric(val label: String, val unitSuffix: String) {
    RECOVERY("Recovery", "%"),
    STRAIN("Strain", ""),
    HRV("HRV", "ms"),
    RHR("RHR", "bpm"),
    SLEEP_HOURS("Sleep", "h"),
    WEIGHT_EWMA("Weight EWMA", ""),
    BODY_FAT("Body Fat", "%"),
    BP_SYSTOLIC("BP Systolic", "mmHg"),
    STEPS("Steps", ""),
    ACTIVE_HOURS("Active Hours", "hrs"),
    LONGEST_SEDENTARY_HRS("Longest Sit", "h"),
    ACTIVE_KCAL("Active kcal", "kcal"),
    ALCOHOL("Alcohol", "dr"),
    NUTRITION_KCAL("Calories", "kcal"),
    PROTEIN_G("Protein", "g"),
    CAFFEINE_MG("Caffeine", "mg"),
    SPO2("SpO2", "%"),
    RESP_RATE("Resp Rate", "br/m"),
    MOOD_PLEASANTNESS("Mood", "/6"),
    MOOD_ENERGY("Energy", "/6"),
    HABITS_PCT("Habits", "%"),
    ;

    fun extract(
        day: DailyMetricSnapshot,
        weightUnit: WeightUnit,
        moodsByDate: Map<String, MoodDaySnapshot>,
        habitsPctByDate: Map<String, Double>,
        alcoholTrackingStartDate: LocalDate? = null,
    ): Double? = when (this) {
        RECOVERY -> day.recoveryScore
        STRAIN -> day.strainScore
        HRV -> day.hrvRmssdMs
        RHR -> day.restingHrBpm
        SLEEP_HOURS -> day.sleepMinutes?.takeIf { it > 0 }?.let { it / 60.0 }
        WEIGHT_EWMA -> (day.ewmaWeightKg ?: day.weightKg)?.let { UnitConverter.convertWeight(it, weightUnit) }
        BODY_FAT -> day.bodyFatPct
        BP_SYSTOLIC -> day.bpSystolicAvg
        STEPS -> day.steps?.toDouble()
        ACTIVE_HOURS -> day.activeHours?.toDouble()
        LONGEST_SEDENTARY_HRS -> day.longestSedentaryMinutes?.let { it / 60.0 }
        ACTIVE_KCAL -> day.activeCaloriesKcal
        ALCOHOL -> AlcoholTrackingPolicy.effectiveAlcoholDrinks(day, alcoholTrackingStartDate)
        NUTRITION_KCAL -> day.nutritionCaloriesKcal
        PROTEIN_G -> day.nutritionProteinGrams
        CAFFEINE_MG -> day.caffeineMg
        SPO2 -> day.spo2Pct
        RESP_RATE -> day.respiratoryRateBpm
        MOOD_PLEASANTNESS -> moodsByDate[day.dateIso]?.avgPleasantness
        MOOD_ENERGY -> moodsByDate[day.dateIso]?.avgEnergy
        HABITS_PCT -> habitsPctByDate[day.dateIso]
    }

    fun formatValue(value: Double, weightUnit: WeightUnit): String = when (this) {
        RECOVERY, BODY_FAT, HABITS_PCT -> String.format(Locale.US, "%.0f%%", value)
        STRAIN, STEPS -> String.format(Locale.US, "%.0f", value)
        ACTIVE_HOURS -> String.format(Locale.US, "%.0f hrs", value)
        LONGEST_SEDENTARY_HRS -> String.format(Locale.US, "%.1fh", value)
        ACTIVE_KCAL, NUTRITION_KCAL -> String.format(Locale.US, "%.0f kcal", value)
        PROTEIN_G -> String.format(Locale.US, "%.0f g", value)
        CAFFEINE_MG -> String.format(Locale.US, "%.0f mg", value)
        HRV, RHR, BP_SYSTOLIC -> String.format(Locale.US, "%.0f %s", value, unitSuffix)
        SLEEP_HOURS -> String.format(Locale.US, "%.1fh", value)
        WEIGHT_EWMA -> String.format(Locale.US, "%.1f %s", value, weightUnit.label)
        ALCOHOL -> String.format(Locale.US, "%.1f dr", value)
        SPO2 -> String.format(Locale.US, "%.1f%%", value)
        RESP_RATE -> String.format(Locale.US, "%.1f", value)
        MOOD_PLEASANTNESS, MOOD_ENERGY -> String.format(Locale.US, "%.1f/6", value)
    }
}

data class CompareCandidate(
    val metric: CompareMetric,
    val correlation: PearsonCorrelationResult?,
)

fun rankCompareCandidates(
    anchor: CompareMetric,
    availableMetrics: List<CompareMetric>,
    seriesByMetric: Map<CompareMetric, List<Double?>>,
    lagDays: Int = 0,
    anchorIsPrimary: Boolean = true,
): List<CompareCandidate> {
    val anchorSeries = seriesByMetric[anchor].orEmpty()
    return availableMetrics.map { candidate ->
        val corr = if (candidate == anchor) {
            null
        } else {
            val candidateSeries = seriesByMetric[candidate].orEmpty()
            val pairCount = minOf(anchorSeries.size, candidateSeries.size)
            val xs = ArrayList<Double>()
            val ys = ArrayList<Double>()
            val end = (pairCount - lagDays).coerceAtLeast(0)
            for (i in 0 until end) {
                val x = if (anchorIsPrimary) anchorSeries[i] else candidateSeries[i]
                val y = if (anchorIsPrimary) candidateSeries[i + lagDays] else anchorSeries[i + lagDays]
                if (x != null && y != null) {
                    xs.add(x)
                    ys.add(y)
                }
            }
            ImpactsStats.pearsonCorrelationTest(xs, ys)
        }
        CompareCandidate(metric = candidate, correlation = corr)
    }.sortedWith(
        compareBy<CompareCandidate>(
            { it.metric == anchor },
            { it.correlation == null },
            { it.correlation?.pValue ?: Double.POSITIVE_INFINITY },
            { -(it.correlation?.r?.let(::abs) ?: -1.0) },
            { it.metric.ordinal },
        ),
    )
}

data class TrendsUiState(
    val range: TrendRange = TrendRange.D30,
    val days: List<DailyMetricSnapshot> = emptyList(),
    val weightUnit: WeightUnit = WeightUnit.LBS,
    val sleepTargetMinutes: Int = SleepDebtCalculator.DEFAULT_TARGET_MINUTES,
    val bpSummary: BpTwoWindowSummary = BpTwoWindowSummary(
        window7d = BpWindowSummary(7, null, null, 0, null),
        window30d = BpWindowSummary(30, null, null, 0, null),
    ),
    val showBodyFatOverlay: Boolean = false,
    val showBpAmPmSplit: Boolean = true,
    val showRecoverySeries: Boolean = true,
    val showHrvSeries: Boolean = true,
    val showRhrSeries: Boolean = true,
    val strainMode: StrainChartMode = StrainChartMode.STRAIN,
    val moodsByDate: Map<String, MoodDaySnapshot> = emptyMap(),
    val habitsPctByDate: Map<String, Double> = emptyMap(),
    val workdaysByDate: Map<String, Boolean> = emptyMap(),
    val effectiveAlcoholStartDate: LocalDate? = null,
    val compareExpanded: Boolean = false,
    val comparePrimary: CompareMetric = CompareMetric.HRV,
    val compareOverlay: CompareMetric = CompareMetric.SLEEP_HOURS,
    val compareLagMode: CompareLagMode = CompareLagMode.SAME_DAY,
    val availableCompareMetrics: List<CompareMetric> = emptyList(),
    val compareCorrelation: PearsonCorrelationResult? = null,
    val compareCorrelationR: Double? = null,
    val comparePairedCount: Int = 0,
    val rankedPrimaryCandidates: List<CompareCandidate> = emptyList(),
    val rankedOverlayCandidates: List<CompareCandidate> = emptyList(),
    val dayOfWeekMetric: DayOfWeekMetric = DayOfWeekMetric.RECOVERY,
    val availableDayOfWeekMetrics: List<DayOfWeekMetric> = emptyList(),
    val dayOfWeekSummary: DayOfWeekRhythmSummary? = null,
    val hasGeminiApiKey: Boolean = false,
    val selectedGeminiModel: GeminiModelOption = GeminiModelOption.FLASH_LITE_3_5,
    val periodSummary: TrendsPeriodInsight? = null,
    val isGeneratingSummary: Boolean = false,
    val summaryError: String? = null,
)

private data class TrendsControls(
    val range: TrendRange = TrendRange.D30,
    val showBodyFat: Boolean = false,
    val showBpSplit: Boolean = true,
    val showRecovery: Boolean = true,
    val showHrv: Boolean = true,
    val showRhr: Boolean = true,
    val strainMode: StrainChartMode = StrainChartMode.STRAIN,
    val compareExpanded: Boolean = false,
    val comparePrimary: CompareMetric = CompareMetric.HRV,
    val compareOverlay: CompareMetric = CompareMetric.SLEEP_HOURS,
    val compareLagMode: CompareLagMode = CompareLagMode.SAME_DAY,
    val dayOfWeekMetric: DayOfWeekMetric = DayOfWeekMetric.RECOVERY,
)

private data class TrendsExternalBundle(
    val valenceLinked: Boolean,
    val regimenLinked: Boolean,
    val regimenExportMs: Long?,
    val moods: List<MoodDaySnapshot>,
    val habits: List<HabitInfo>,
    val habitLogs: List<HabitLogDay>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TrendsViewModel(
    repository: BaselineRepository,
    preferencesRepository: BaselinePreferencesRepository,
    externalBridgeRepository: ExternalBridgeRepository,
    geminiApiKeyStore: GeminiApiKeyStore,
    private val aiInsightsRepository: AiInsightsRepository,
    workdayRepository: WorkdayRepository,
) : ViewModel() {
    private val controls = MutableStateFlow(TrendsControls())
    private val isGeneratingSummary = MutableStateFlow(false)
    private val summaryError = MutableStateFlow<String?>(null)

    private val externalFlow = combine(
        preferencesRepository.preferencesFlow,
        externalBridgeRepository.moodFlow,
        externalBridgeRepository.habitMetaFlow,
        externalBridgeRepository.habitDailyFlow,
    ) { prefs, moods, habits, logs ->
        TrendsExternalBundle(
            valenceLinked = prefs.isLinked(ExternalSource.VALENCE),
            regimenLinked = prefs.isLinked(ExternalSource.REGIMEN),
            regimenExportMs = prefs.regimenLastImportedExportMs,
            moods = moods,
            habits = habits,
            habitLogs = logs,
        )
    }

    private val coreUiFlow: StateFlow<TrendsUiState> = combine(
        repository.allDaysFlow,
        preferencesRepository.preferencesFlow,
        externalFlow,
        controls,
        workdayRepository.workdayFlagsByDateFlow,
    ) { allDays, prefs, ext, ctrl, workdaysByDate ->
        val sorted = allDays.sortedBy { it.date }
        val effectiveAlcoholStartDate = AlcoholTrackingPolicy.resolveStartDate(
            allDays = sorted,
            configuredStartDateIso = prefs.alcoholTrackingStartDateIso,
        )
        val slice = buildCalendarWindow(sorted, ctrl.range.days)
        val bpSummary = BpSummaryCalculator.summarize(sorted)
        val moodsByDate = if (ext.valenceLinked) ext.moods.associateBy { it.dateIso } else emptyMap()
        val habitsByDate = if (ext.regimenLinked) {
            val exportDate = ext.regimenExportMs?.let {
                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
            }
            val logsByDate = ext.habitLogs.groupBy { it.dateIso }
            buildMap {
                for (day in slice) {
                    val pct = GeminiShareLauncher.computeHabitsCompletedPct(
                        date = day.date,
                        habits = ext.habits,
                        logsForDate = logsByDate[day.dateIso].orEmpty(),
                        regimenExportDate = exportDate,
                    )
                    if (pct != null) put(day.dateIso, pct)
                }
            }
        } else {
            emptyMap()
        }

        val availableMetrics = CompareMetric.entries.filter { metric ->
            slice.any {
                metric.extract(it, prefs.weightUnit, moodsByDate, habitsByDate, effectiveAlcoholStartDate) != null
            }
        }
        val seriesByMetric = availableMetrics.associateWith { metric ->
            slice.map { metric.extract(it, prefs.weightUnit, moodsByDate, habitsByDate, effectiveAlcoholStartDate) }
        }
        val effectivePrimary = if (ctrl.comparePrimary in availableMetrics) {
            ctrl.comparePrimary
        } else {
            availableMetrics.firstOrNull() ?: CompareMetric.HRV
        }
        val effectiveOverlay = if (ctrl.compareOverlay in availableMetrics) {
            ctrl.compareOverlay
        } else {
            availableMetrics.firstOrNull { it != effectivePrimary } ?: effectivePrimary
        }
        val lagDays = ctrl.compareLagMode.lagDays
        val pairedXs = ArrayList<Double>()
        val pairedYs = ArrayList<Double>()
        val seriesA = seriesByMetric[effectivePrimary].orEmpty()
        val seriesB = seriesByMetric[effectiveOverlay].orEmpty()
        val pairEnd = (slice.size - lagDays).coerceAtLeast(0)
        for (i in 0 until pairEnd) {
            val x = seriesA.getOrNull(i)
            val y = seriesB.getOrNull(i + lagDays)
            if (x != null && y != null) {
                pairedXs.add(x)
                pairedYs.add(y)
            }
        }
        val compareCorrelation = if (effectivePrimary != effectiveOverlay) {
            ImpactsStats.pearsonCorrelationTest(pairedXs, pairedYs)
        } else {
            null
        }
        val rankedPrimaryCandidates = rankCompareCandidates(
            anchor = effectiveOverlay,
            availableMetrics = availableMetrics,
            seriesByMetric = seriesByMetric,
            lagDays = lagDays,
            anchorIsPrimary = false,
        )
        val rankedOverlayCandidates = rankCompareCandidates(
            anchor = effectivePrimary,
            availableMetrics = availableMetrics,
            seriesByMetric = seriesByMetric,
            lagDays = lagDays,
            anchorIsPrimary = true,
        )

        val availableDowMetrics = DayOfWeekRhythmHelper.availableMetrics(
            days = slice,
            moodsByDate = moodsByDate,
            effectiveAlcoholStartDate = effectiveAlcoholStartDate,
        )
        val effectiveDowMetric = if (ctrl.dayOfWeekMetric in availableDowMetrics) {
            ctrl.dayOfWeekMetric
        } else {
            availableDowMetrics.firstOrNull() ?: DayOfWeekMetric.RECOVERY
        }
        val dowSummary = DayOfWeekRhythmHelper.compute(
            metric = effectiveDowMetric,
            days = slice,
            moodsByDate = moodsByDate,
            effectiveAlcoholStartDate = effectiveAlcoholStartDate,
        )

        TrendsUiState(
            range = ctrl.range,
            days = slice,
            weightUnit = prefs.weightUnit,
            sleepTargetMinutes = prefs.sleepTargetMinutes,
            bpSummary = bpSummary,
            showBodyFatOverlay = ctrl.showBodyFat,
            showBpAmPmSplit = ctrl.showBpSplit,
            showRecoverySeries = ctrl.showRecovery,
            showHrvSeries = ctrl.showHrv,
            showRhrSeries = ctrl.showRhr,
            strainMode = ctrl.strainMode,
            moodsByDate = moodsByDate,
            habitsPctByDate = habitsByDate,
            workdaysByDate = workdaysByDate,
            effectiveAlcoholStartDate = effectiveAlcoholStartDate,
            compareExpanded = ctrl.compareExpanded,
            comparePrimary = effectivePrimary,
            compareOverlay = effectiveOverlay,
            compareLagMode = ctrl.compareLagMode,
            availableCompareMetrics = availableMetrics,
            compareCorrelation = compareCorrelation,
            compareCorrelationR = compareCorrelation?.r,
            comparePairedCount = pairedXs.size,
            rankedPrimaryCandidates = rankedPrimaryCandidates,
            rankedOverlayCandidates = rankedOverlayCandidates,
            dayOfWeekMetric = effectiveDowMetric,
            availableDayOfWeekMetrics = availableDowMetrics,
            dayOfWeekSummary = dowSummary,
            selectedGeminiModel = prefs.geminiModel,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TrendsUiState(),
    )

    private val periodSummaryFlow = coreUiFlow
        .combine(controls) { core, ctrl ->
            val latest = core.days.lastOrNull()?.dateIso ?: return@combine null
            "trends:${ctrl.range.name}:${core.selectedGeminiModel.name}:$latest"
        }
        .distinctUntilChanged()
        .flatMapLatest { key ->
            if (key == null) flowOf(null) else aiInsightsRepository.observeTrendsSummary(key)
        }

    val uiState: StateFlow<TrendsUiState> = combine(
        coreUiFlow,
        geminiApiKeyStore.hasKeyFlow,
        periodSummaryFlow,
        isGeneratingSummary,
        summaryError,
    ) { core, hasKey, summary, generating, err ->
        core.copy(
            hasGeminiApiKey = hasKey,
            periodSummary = summary,
            isGeneratingSummary = generating,
            summaryError = err,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TrendsUiState(),
    )

    fun setRange(range: TrendRange) {
        summaryError.value = null
        controls.update { it.copy(range = range) }
    }
    fun toggleBodyFatOverlay() = controls.update { it.copy(showBodyFat = !it.showBodyFat) }
    fun toggleBpAmPmSplit() = controls.update { it.copy(showBpSplit = !it.showBpSplit) }
    fun toggleRecoverySeries() = controls.update { it.copy(showRecovery = !it.showRecovery) }
    fun toggleHrvSeries() = controls.update { it.copy(showHrv = !it.showHrv) }
    fun toggleRhrSeries() = controls.update { it.copy(showRhr = !it.showRhr) }
    fun setStrainMode(mode: StrainChartMode) = controls.update { it.copy(strainMode = mode) }
    fun toggleCompareExpanded() = controls.update { it.copy(compareExpanded = !it.compareExpanded) }
    fun setComparePrimary(metric: CompareMetric) = controls.update { it.copy(comparePrimary = metric) }
    fun setCompareOverlay(metric: CompareMetric) = controls.update { it.copy(compareOverlay = metric) }
    fun setCompareLagMode(mode: CompareLagMode) = controls.update { it.copy(compareLagMode = mode) }
    fun setDayOfWeekMetric(metric: DayOfWeekMetric) = controls.update { it.copy(dayOfWeekMetric = metric) }

    fun generatePeriodSummary(forceRefresh: Boolean = false) {
        if (isGeneratingSummary.value) return
        val current = coreUiFlow.value
        val latest = current.days.lastOrNull()?.dateIso ?: return
        val cacheKey = "trends:${current.range.name}:${current.selectedGeminiModel.name}:$latest"
        val dowRecovery = DayOfWeekRhythmHelper.compute(
            DayOfWeekMetric.RECOVERY,
            current.days,
            current.moodsByDate,
            current.effectiveAlcoholStartDate,
        )
        val dowSleep = DayOfWeekRhythmHelper.compute(
            DayOfWeekMetric.SLEEP,
            current.days,
            current.moodsByDate,
            current.effectiveAlcoholStartDate,
        )
        val json = AiInsightsPromptBuilder.buildTrendsSummaryJson(
            rangeLabel = current.range.label,
            days = current.days,
            weightUnit = current.weightUnit,
            bpSummary = current.bpSummary,
            moodsByDate = current.moodsByDate,
            habitsPctByDate = current.habitsPctByDate,
            effectiveAlcoholStartDate = current.effectiveAlcoholStartDate,
            dayOfWeekRecovery = dowRecovery,
            dayOfWeekSleep = dowSleep,
            comparePrimaryLabel = current.comparePrimary.label,
            compareOverlayLabel = current.compareOverlay.label,
            compareLagLabel = current.compareLagMode.label,
            compareCorrelation = current.compareCorrelation,
            workdaysByDate = current.workdaysByDate,
        )
        viewModelScope.launch {
            isGeneratingSummary.value = true
            summaryError.value = null
            try {
                when (val result = aiInsightsRepository.generateTrendsSummary(cacheKey, json, forceRefresh)) {
                    is AiGenerationResult.Success -> summaryError.value = null
                    is AiGenerationResult.Error -> summaryError.value = result.message
                }
            } finally {
                isGeneratingSummary.value = false
            }
        }
    }
}
