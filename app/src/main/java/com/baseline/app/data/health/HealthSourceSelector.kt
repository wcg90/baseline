package com.baseline.app.data.health

import com.baseline.app.data.preferences.MetricSourceCategory
import java.time.LocalDate

/**
 * Streaming accumulator for computing daily averages per source package without
 * buffering thousands of raw records in memory.
 */
class RunningAverage {
    var sum: Double = 0.0
        private set
    var count: Int = 0
        private set

    fun add(value: Double) {
        if (!value.isFinite()) return
        sum += value
        count += 1
    }

    val average: Double?
        get() = if (count > 0) sum / count else null
}

data class PageSlice<T>(
    val items: List<T>,
    val nextPageToken: String?,
)

data class PaginatedReadStatus(
    val completed: Boolean,
    val pagesRead: Int,
)

/**
 * Consumes paginated Health Connect reads up to [maxPages].
 * Returns [PaginatedReadStatus.completed] = true only when the source reports
 * no further page token (or repeats the current token).
 */
suspend fun <T> consumeAllPages(
    maxPages: Int,
    fetchPage: suspend (pageToken: String?) -> PageSlice<T>,
    onPage: (List<T>) -> Unit,
): PaginatedReadStatus {
    var pageToken: String? = null
    var pages = 0
    while (pages < maxPages) {
        val slice = fetchPage(pageToken)
        onPage(slice.items)
        pages += 1
        val next = slice.nextPageToken
        if (next.isNullOrEmpty() || next == pageToken) {
            return PaginatedReadStatus(completed = true, pagesRead = pages)
        }
        pageToken = next
    }
    return PaginatedReadStatus(completed = false, pagesRead = pages)
}

/**
 * Pure-Kotlin deterministic single-source selection and deduplication helper
 * for Health Connect metrics.
 */
object HealthSourceSelector {
    const val PKG_FITBIT = "com.fitbit.FitbitMobile"
    const val PKG_WITHINGS = "com.withings.wiscale2"
    const val PKG_GARMIN = "com.garmin.android.apps.connectmobile"
    const val PKG_OURA = "com.ouraring.oura"
    const val PKG_WHOOP = "com.whoop.android"
    const val PKG_SAMSUNG_HEALTH = "com.sec.android.app.shealth"
    const val PKG_GOOGLE_FIT = "com.google.android.apps.fitness"
    const val PKG_HEALTH_CONNECT = "com.google.android.apps.healthdata"
    const val PKG_DRINK_TRACKER = "com.wcg90.drinktracker"
    const val PKG_DRINK_TRACKER_LEGACY = "com.drinktracker.app"
    const val PKG_CRONOMETER = "com.cronometer.android.gold"
    const val PKG_MYFITNESSPAL = "com.myfitnesspal.android"

    private const val RANK_UNKNOWN_PRIMARY = 50
    const val RANK_AGGREGATOR_THRESHOLD = 100
    private const val RANK_BLANK = 200

    /**
     * Returns true when [packageName] represents a direct/primary source rather than
     * an aggregator or echo app (MyFitnessPal/Cronometer for weight, Google Fit, Health Connect).
     */
    fun isPrimarySource(packageName: String, category: MetricSourceCategory): Boolean =
        priorityRank(packageName, category) < RANK_AGGREGATOR_THRESHOLD

    /**
     * Lower rank = higher priority for [category].
     * Aggregator/mirror apps (Google Fit, Health Connect) and echo apps rank below unknown
     * direct sources so primary wearable/scale apps are deterministically preferred.
     */
    fun priorityRank(packageName: String, category: MetricSourceCategory): Int {
        if (packageName.isBlank()) return RANK_BLANK
        return when (category) {
            MetricSourceCategory.HRV,
            MetricSourceCategory.RESTING_HR,
            MetricSourceCategory.WORKOUTS,
            MetricSourceCategory.SLEEP,
            MetricSourceCategory.SPO2,
            MetricSourceCategory.RESPIRATORY_RATE,
            MetricSourceCategory.STEPS,
            -> when (packageName) {
                PKG_FITBIT -> 0
                PKG_OURA -> 1
                PKG_WHOOP -> 2
                PKG_GARMIN -> 3
                PKG_WITHINGS -> 4
                PKG_SAMSUNG_HEALTH -> 5
                PKG_GOOGLE_FIT -> 100
                PKG_HEALTH_CONNECT -> 101
                else -> RANK_UNKNOWN_PRIMARY
            }

            MetricSourceCategory.WEIGHT_BODY_COMP -> when (packageName) {
                PKG_FITBIT -> 0
                PKG_WITHINGS -> 1
                PKG_GARMIN -> 2
                PKG_SAMSUNG_HEALTH -> 3
                PKG_OURA -> 4
                PKG_WHOOP -> 5
                PKG_MYFITNESSPAL -> 100
                PKG_CRONOMETER -> 101
                PKG_GOOGLE_FIT -> 102
                PKG_HEALTH_CONNECT -> 103
                else -> RANK_UNKNOWN_PRIMARY
            }

            MetricSourceCategory.BLOOD_PRESSURE -> when (packageName) {
                PKG_WITHINGS -> 0
                PKG_FITBIT -> 1
                PKG_GARMIN -> 2
                PKG_SAMSUNG_HEALTH -> 3
                PKG_GOOGLE_FIT -> 100
                PKG_HEALTH_CONNECT -> 101
                else -> RANK_UNKNOWN_PRIMARY
            }

            MetricSourceCategory.NUTRITION -> when (packageName) {
                PKG_CRONOMETER -> 0
                PKG_MYFITNESSPAL -> 1
                PKG_FITBIT -> 2
                PKG_SAMSUNG_HEALTH -> 3
                PKG_GOOGLE_FIT -> 100
                PKG_HEALTH_CONNECT -> 101
                else -> RANK_UNKNOWN_PRIMARY
            }

            MetricSourceCategory.ALCOHOL -> when (packageName) {
                PKG_DRINK_TRACKER -> 0
                PKG_DRINK_TRACKER_LEGACY -> 1
                PKG_FITBIT -> 2
                PKG_GOOGLE_FIT -> 100
                PKG_HEALTH_CONNECT -> 101
                else -> RANK_UNKNOWN_PRIMARY
            }
        }
    }

    /**
     * Deterministically chooses a single package from [candidates]:
     * 1. lowest [priorityRank]
     * 2. highest distinct day count
     * 3. highest record count
     * 4. lexicographical package name ascending
     */
    fun selectSinglePackage(
        candidates: Set<String>,
        category: MetricSourceCategory,
        dayCounts: Map<String, Int> = emptyMap(),
        recordCounts: Map<String, Int> = emptyMap(),
    ): String? {
        if (candidates.isEmpty()) return null
        return candidates.minWithOrNull(
            compareBy<String>(
                { priorityRank(it, category) },
                { -(dayCounts[it] ?: 0) },
                { -(recordCounts[it] ?: 0) },
                { it },
            ),
        )
    }

    /**
     * Filters [items] down to a single source package for the whole category window.
     * When [preferredPackage] is set, only records from that package are returned.
     */
    fun <T> filterCategorySingleSource(
        items: List<T>,
        category: MetricSourceCategory,
        preferredPackage: String?,
        packageOf: (T) -> String,
        dateOf: (T) -> LocalDate,
    ): List<T> {
        if (items.isEmpty()) return emptyList()
        if (!preferredPackage.isNullOrBlank()) {
            return items.filter { packageOf(it) == preferredPackage }
        }
        val daysByPkg = HashMap<String, MutableSet<LocalDate>>()
        val countsByPkg = HashMap<String, Int>()
        for (item in items) {
            val pkg = packageOf(item)
            daysByPkg.getOrPut(pkg) { HashSet() }.add(dateOf(item))
            countsByPkg[pkg] = (countsByPkg[pkg] ?: 0) + 1
        }
        val dayCounts = daysByPkg.mapValues { it.value.size }
        val winner = selectSinglePackage(
            candidates = countsByPkg.keys,
            category = category,
            dayCounts = dayCounts,
            recordCounts = countsByPkg,
        ) ?: return emptyList()
        return items.filter { packageOf(it) == winner }
    }

    /**
     * Groups [items] by date and selects a single source package per date.
     * Uses global day/record counts for deterministic tie-breaking when no preference is set.
     */
    fun <T> filterPerDateSingleSource(
        items: List<T>,
        category: MetricSourceCategory,
        preferredPackage: String?,
        packageOf: (T) -> String,
        dateOf: (T) -> LocalDate,
    ): Map<LocalDate, List<T>> {
        if (items.isEmpty()) return emptyMap()
        if (!preferredPackage.isNullOrBlank()) {
            return items.filter { packageOf(it) == preferredPackage }.groupBy(dateOf)
        }
        val daysByPkg = HashMap<String, MutableSet<LocalDate>>()
        val countsByPkg = HashMap<String, Int>()
        for (item in items) {
            val pkg = packageOf(item)
            daysByPkg.getOrPut(pkg) { HashSet() }.add(dateOf(item))
            countsByPkg[pkg] = (countsByPkg[pkg] ?: 0) + 1
        }
        val dayCounts = daysByPkg.mapValues { it.value.size }
        return items.groupBy(dateOf).mapValues { (_, dayItems) ->
            val byPkg = dayItems.groupBy(packageOf)
            val winner = selectSinglePackage(
                candidates = byPkg.keys,
                category = category,
                dayCounts = dayCounts,
                recordCounts = countsByPkg,
            )
            if (winner != null) byPkg[winner].orEmpty() else emptyList()
        }.filterValues { it.isNotEmpty() }
    }

    /**
     * Groups [items] by date and selects a single source package per date, excluding
     * aggregator/echo apps (rank >= [RANK_AGGREGATOR_THRESHOLD]) across the whole window
     * whenever at least one primary source exists.
     */
    fun <T> filterPrimaryPerDateSingleSource(
        items: List<T>,
        category: MetricSourceCategory,
        preferredPackage: String?,
        packageOf: (T) -> String,
        dateOf: (T) -> LocalDate,
    ): Map<LocalDate, List<T>> {
        if (items.isEmpty()) return emptyMap()
        if (!preferredPackage.isNullOrBlank()) {
            return items.filter { packageOf(it) == preferredPackage }.groupBy(dateOf)
        }
        val hasPrimary = items.any { isPrimarySource(packageOf(it), category) }
        val eligible = if (hasPrimary) {
            items.filter { isPrimarySource(packageOf(it), category) }
        } else {
            items
        }
        val daysByPkg = HashMap<String, MutableSet<LocalDate>>()
        val countsByPkg = HashMap<String, Int>()
        for (item in eligible) {
            val pkg = packageOf(item)
            daysByPkg.getOrPut(pkg) { HashSet() }.add(dateOf(item))
            countsByPkg[pkg] = (countsByPkg[pkg] ?: 0) + 1
        }
        val dayCounts = daysByPkg.mapValues { it.value.size }
        return eligible.groupBy(dateOf).mapValues { (_, dayItems) ->
            val byPkg = dayItems.groupBy(packageOf)
            val winner = selectSinglePackage(
                candidates = byPkg.keys,
                category = category,
                dayCounts = dayCounts,
                recordCounts = countsByPkg,
            )
            if (winner != null) byPkg[winner].orEmpty() else emptyList()
        }.filterValues { it.isNotEmpty() }
    }

    /**
     * Resolves daily averages from per-date, per-package [RunningAverage] buckets
     * without blending values across packages.
     */
    fun selectDailyAverages(
        bucketsByDateAndPkg: Map<LocalDate, Map<String, RunningAverage>>,
        category: MetricSourceCategory,
        preferredPackage: String?,
        categoryWide: Boolean,
        excludeAggregatorsWhenPrimaryPresent: Boolean = false,
    ): Map<LocalDate, Double> {
        if (bucketsByDateAndPkg.isEmpty()) return emptyMap()
        if (!preferredPackage.isNullOrBlank()) {
            val result = LinkedHashMap<LocalDate, Double>()
            for ((date, byPkg) in bucketsByDateAndPkg) {
                val avg = byPkg[preferredPackage]?.average ?: continue
                result[date] = avg
            }
            return result
        }

        val filterToPrimary = excludeAggregatorsWhenPrimaryPresent && bucketsByDateAndPkg.values.any { byPkg ->
            byPkg.any { (pkg, acc) -> acc.count > 0 && isPrimarySource(pkg, category) }
        }

        val dayCounts = HashMap<String, Int>()
        val recordCounts = HashMap<String, Int>()
        for ((_, byPkg) in bucketsByDateAndPkg) {
            for ((pkg, acc) in byPkg) {
                if (acc.count <= 0) continue
                if (filterToPrimary && !isPrimarySource(pkg, category)) continue
                dayCounts[pkg] = (dayCounts[pkg] ?: 0) + 1
                recordCounts[pkg] = (recordCounts[pkg] ?: 0) + acc.count
            }
        }
        if (recordCounts.isEmpty()) return emptyMap()

        val result = LinkedHashMap<LocalDate, Double>()
        if (categoryWide) {
            val winner = selectSinglePackage(
                candidates = recordCounts.keys,
                category = category,
                dayCounts = dayCounts,
                recordCounts = recordCounts,
            ) ?: return emptyMap()
            for ((date, byPkg) in bucketsByDateAndPkg) {
                val avg = byPkg[winner]?.average ?: continue
                result[date] = avg
            }
        } else {
            for ((date, byPkg) in bucketsByDateAndPkg) {
                val validPkgs = byPkg.filter { (pkg, acc) ->
                    acc.count > 0 && (!filterToPrimary || isPrimarySource(pkg, category))
                }.keys
                val winner = selectSinglePackage(
                    candidates = validPkgs,
                    category = category,
                    dayCounts = dayCounts,
                    recordCounts = recordCounts,
                ) ?: continue
                val avg = byPkg[winner]?.average ?: continue
                result[date] = avg
            }
        }
        return result
    }

    /**
     * Deduplicates daily alcohol counts across packages so renames (e.g.,
     * `com.drinktracker.app` -> `com.wcg90.drinktracker`) or duplicate writers
     * never double-count drinks on the same date while preserving historical dates
     * written only by the legacy package.
     */
    fun deduplicateAlcoholCountsByDate(
        countsByDateAndPkg: Map<LocalDate, Map<String, Int>>,
        preferredPackage: String?,
    ): Map<LocalDate, Int> {
        if (countsByDateAndPkg.isEmpty()) return emptyMap()
        if (!preferredPackage.isNullOrBlank()) {
            val result = LinkedHashMap<LocalDate, Int>()
            for ((date, byPkg) in countsByDateAndPkg) {
                val count = byPkg[preferredPackage] ?: continue
                if (count > 0) result[date] = count
            }
            return result
        }

        val dayCounts = HashMap<String, Int>()
        val totalCounts = HashMap<String, Int>()
        for ((_, byPkg) in countsByDateAndPkg) {
            for ((pkg, count) in byPkg) {
                if (count <= 0) continue
                dayCounts[pkg] = (dayCounts[pkg] ?: 0) + 1
                totalCounts[pkg] = (totalCounts[pkg] ?: 0) + count
            }
        }
        if (totalCounts.isEmpty()) return emptyMap()

        val result = LinkedHashMap<LocalDate, Int>()
        for ((date, byPkg) in countsByDateAndPkg) {
            val validPkgs = byPkg.filterValues { it > 0 }.keys
            val winner = selectSinglePackage(
                candidates = validPkgs,
                category = MetricSourceCategory.ALCOHOL,
                dayCounts = dayCounts,
                recordCounts = totalCounts,
            ) ?: continue
            val count = byPkg[winner] ?: continue
            if (count > 0) result[date] = count
        }
        return result
    }
}
