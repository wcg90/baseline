package com.baseline.app.data.health

import com.baseline.app.data.preferences.MetricSourceCategory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HealthSourceSelectorTest {

    private data class WeightSample(
        val date: LocalDate,
        val kg: Double,
        val pkg: String,
    )

    private fun avgOf(vararg values: Double): RunningAverage =
        RunningAverage().apply { values.forEach(::add) }

    @Test
    fun restingHr_singleSourceFallback_prefersFitbitOverAveraging() {
        val day = LocalDate.of(2026, 12, 20)
        val buckets = mapOf(
            day to mapOf(
                HealthSourceSelector.PKG_FITBIT to avgOf(74.0),
                HealthSourceSelector.PKG_GOOGLE_FIT to avgOf(71.0),
            ),
        )
        val result = HealthSourceSelector.selectDailyAverages(
            bucketsByDateAndPkg = buckets,
            category = MetricSourceCategory.RESTING_HR,
            preferredPackage = null,
            categoryWide = true,
        )
        assertEquals(74.0, result[day]!!, 0.0001)
    }

    @Test
    fun hrv_singleSourceFallback_prefersFitbitOverBlending() {
        val day = LocalDate.of(2026, 12, 20)
        val buckets = mapOf(
            day to mapOf(
                HealthSourceSelector.PKG_FITBIT to avgOf(21.85),
                "com.example.secondary" to avgOf(1.17),
            ),
        )
        val result = HealthSourceSelector.selectDailyAverages(
            bucketsByDateAndPkg = buckets,
            category = MetricSourceCategory.HRV,
            preferredPackage = null,
            categoryWide = true,
        )
        assertEquals(21.85, result[day]!!, 0.0001)
    }

    @Test
    fun weight_singleSourceFallback_excludesSecondaryEchoesAndFlatlines() {
        val day1 = LocalDate.of(2026, 9, 1)
        val day10 = LocalDate.of(2026, 9, 10)
        val samples = buildList {
            // Primary Fitbit weigh-ins only on Day 1 and Day 10
            add(WeightSample(day1, 104.73, HealthSourceSelector.PKG_FITBIT))
            add(WeightSample(day10, 103.92, HealthSourceSelector.PKG_FITBIT))
            // Secondary app echoes Day 1 rounded to 0.1 kg onto Day 2 and flatlines 95 days
            for (offset in 1..95) {
                add(WeightSample(day1.plusDays(offset.toLong()), 104.7, HealthSourceSelector.PKG_MYFITNESSPAL))
            }
        }
        val filtered = HealthSourceSelector.filterPrimaryPerDateSingleSource(
            items = samples,
            category = MetricSourceCategory.WEIGHT_BODY_COMP,
            preferredPackage = null,
            packageOf = { it.pkg },
            dateOf = { it.date },
        ).values.flatten()
        assertEquals(2, filtered.size)
        assertEquals(setOf(day1, day10), filtered.map { it.date }.toSet())
        assertTrue(filtered.all { it.pkg == HealthSourceSelector.PKG_FITBIT })
        assertNull(filtered.find { it.date == day1.plusDays(1) })
    }

    @Test
    fun weight_primaryPerDate_preservesDailyScaleWhenHigherRankedAppHasSingleWeighIn() {
        val nov2 = LocalDate.of(2026, 11, 2)
        val dec4 = LocalDate.of(2026, 12, 4)
        val dec23 = LocalDate.of(2026, 12, 23)
        val dec24 = LocalDate.of(2026, 12, 24)
        val scalePkg = "com.example.smartscale"
        val samples = buildList {
            add(WeightSample(nov2, 106.4, HealthSourceSelector.PKG_FITBIT))
            for (dayOffset in 0..20) {
                add(WeightSample(dec4.plusDays(dayOffset.toLong()), 102.5 - dayOffset * 0.05, scalePkg))
            }
        }
        val fullWindow = HealthSourceSelector.filterPrimaryPerDateSingleSource(
            items = samples,
            category = MetricSourceCategory.WEIGHT_BODY_COMP,
            preferredPackage = null,
            packageOf = { it.pkg },
            dateOf = { it.date },
        )
        assertEquals(22, fullWindow.size)
        assertEquals(HealthSourceSelector.PKG_FITBIT, fullWindow[nov2]!!.single().pkg)
        assertEquals(scalePkg, fullWindow[dec4]!!.single().pkg)
        assertEquals(scalePkg, fullWindow[dec23]!!.single().pkg)
        assertEquals(scalePkg, fullWindow[dec24]!!.single().pkg)

        // 7-day incremental window (Dec 18..24) must match 365-day window on Dec 23-24
        val weekWindow = HealthSourceSelector.filterPrimaryPerDateSingleSource(
            items = samples.filter { !it.date.isBefore(LocalDate.of(2026, 12, 18)) },
            category = MetricSourceCategory.WEIGHT_BODY_COMP,
            preferredPackage = null,
            packageOf = { it.pkg },
            dateOf = { it.date },
        )
        assertEquals(weekWindow[dec23], fullWindow[dec23])
        assertEquals(weekWindow[dec24], fullWindow[dec24])
    }

    @Test
    fun weight_primaryPerDate_fallsBackToAggregatorWhenNoPrimaryExists() {
        val day1 = LocalDate.of(2026, 12, 20)
        val day2 = LocalDate.of(2026, 12, 21)
        val samples = listOf(
            WeightSample(day1, 90.0, HealthSourceSelector.PKG_MYFITNESSPAL),
            WeightSample(day2, 89.8, HealthSourceSelector.PKG_MYFITNESSPAL),
        )
        val result = HealthSourceSelector.filterPrimaryPerDateSingleSource(
            items = samples,
            category = MetricSourceCategory.WEIGHT_BODY_COMP,
            preferredPackage = null,
            packageOf = { it.pkg },
            dateOf = { it.date },
        )
        assertEquals(2, result.size)
        assertEquals(90.0, result[day1]!!.single().kg, 0.0001)
        assertEquals(89.8, result[day2]!!.single().kg, 0.0001)
    }

    @Test
    fun hrvAndRestingHr_primaryPerDate_preservesBothWearableErasAndExcludesGoogleFitEchoes() {
        val day1 = LocalDate.of(2026, 11, 2)
        val day2 = LocalDate.of(2026, 12, 10)
        val day3 = LocalDate.of(2026, 12, 11)
        val buckets = mapOf(
            day1 to mapOf(
                HealthSourceSelector.PKG_FITBIT to avgOf(42.0),
                HealthSourceSelector.PKG_OURA to avgOf(38.0),
                HealthSourceSelector.PKG_GOOGLE_FIT to avgOf(99.0),
            ),
            day2 to mapOf(
                HealthSourceSelector.PKG_OURA to avgOf(45.0),
                HealthSourceSelector.PKG_GOOGLE_FIT to avgOf(99.0),
            ),
            day3 to mapOf(
                HealthSourceSelector.PKG_GOOGLE_FIT to avgOf(99.0),
            ),
        )
        val hrv = HealthSourceSelector.selectDailyAverages(
            bucketsByDateAndPkg = buckets,
            category = MetricSourceCategory.HRV,
            preferredPackage = null,
            categoryWide = false,
            excludeAggregatorsWhenPrimaryPresent = true,
        )
        // Same-day overlap picks Fitbit (no blending); Oura day preserved; Google Fit echo excluded
        assertEquals(42.0, hrv[day1]!!, 0.0001)
        assertEquals(45.0, hrv[day2]!!, 0.0001)
        assertNull(hrv[day3])

        val rhr = HealthSourceSelector.selectDailyAverages(
            bucketsByDateAndPkg = buckets,
            category = MetricSourceCategory.RESTING_HR,
            preferredPackage = null,
            categoryWide = false,
            excludeAggregatorsWhenPrimaryPresent = true,
        )
        assertEquals(42.0, rhr[day1]!!, 0.0001)
        assertEquals(45.0, rhr[day2]!!, 0.0001)
        assertNull(rhr[day3])
    }

    @Test
    fun explicitPreferredPackage_isStrictlyRespected() {
        val day1 = LocalDate.of(2026, 12, 20)
        val day2 = LocalDate.of(2026, 12, 21)
        val buckets = mapOf(
            day1 to mapOf(
                HealthSourceSelector.PKG_FITBIT to avgOf(22.0),
                HealthSourceSelector.PKG_OURA to avgOf(48.0),
            ),
            day2 to mapOf(
                HealthSourceSelector.PKG_FITBIT to avgOf(24.0),
            ),
        )
        val result = HealthSourceSelector.selectDailyAverages(
            bucketsByDateAndPkg = buckets,
            category = MetricSourceCategory.HRV,
            preferredPackage = HealthSourceSelector.PKG_OURA,
            categoryWide = true,
        )
        assertEquals(48.0, result[day1]!!, 0.0001)
        assertNull(result[day2])
    }

    @Test
    fun unknownPackages_tieBreakDeterministically() {
        val pkgA = "com.example.alpha"
        val pkgB = "com.example.beta"
        // Unknown non-aggregator beats Google Fit
        assertEquals(
            pkgB,
            HealthSourceSelector.selectSinglePackage(
                candidates = setOf(HealthSourceSelector.PKG_GOOGLE_FIT, pkgB),
                category = MetricSourceCategory.HRV,
                dayCounts = mapOf(HealthSourceSelector.PKG_GOOGLE_FIT to 90, pkgB to 10),
            ),
        )
        // More distinct days wins between equal-rank unknowns
        assertEquals(
            pkgB,
            HealthSourceSelector.selectSinglePackage(
                candidates = setOf(pkgA, pkgB),
                category = MetricSourceCategory.HRV,
                dayCounts = mapOf(pkgA to 5, pkgB to 12),
                recordCounts = mapOf(pkgA to 100, pkgB to 12),
            ),
        )
        // Higher record count wins when distinct days tie
        assertEquals(
            pkgB,
            HealthSourceSelector.selectSinglePackage(
                candidates = setOf(pkgA, pkgB),
                category = MetricSourceCategory.HRV,
                dayCounts = mapOf(pkgA to 10, pkgB to 10),
                recordCounts = mapOf(pkgA to 10, pkgB to 25),
            ),
        )
        // Lexicographical order wins full tie
        assertEquals(
            pkgA,
            HealthSourceSelector.selectSinglePackage(
                candidates = setOf(pkgB, pkgA),
                category = MetricSourceCategory.HRV,
                dayCounts = mapOf(pkgA to 10, pkgB to 10),
                recordCounts = mapOf(pkgA to 20, pkgB to 20),
            ),
        )
    }

    @Test
    fun alcoholDeduplication_handlesPackageRenameWithoutDoubling() {
        val oldDate = LocalDate.of(2026, 10, 1)
        val overlapDate = LocalDate.of(2026, 11, 15)
        val newDate = LocalDate.of(2026, 12, 20)
        val countsByDateAndPkg = mapOf(
            oldDate to mapOf(HealthSourceSelector.PKG_DRINK_TRACKER_LEGACY to 2),
            overlapDate to mapOf(
                HealthSourceSelector.PKG_DRINK_TRACKER_LEGACY to 3,
                HealthSourceSelector.PKG_DRINK_TRACKER to 3,
            ),
            newDate to mapOf(HealthSourceSelector.PKG_DRINK_TRACKER to 1),
        )

        val autoResult = HealthSourceSelector.deduplicateAlcoholCountsByDate(
            countsByDateAndPkg = countsByDateAndPkg,
            preferredPackage = null,
        )
        assertEquals(2, autoResult[oldDate])
        assertEquals(3, autoResult[overlapDate]) // NOT 6
        assertEquals(1, autoResult[newDate])

        val explicitLegacy = HealthSourceSelector.deduplicateAlcoholCountsByDate(
            countsByDateAndPkg = countsByDateAndPkg,
            preferredPackage = HealthSourceSelector.PKG_DRINK_TRACKER_LEGACY,
        )
        assertEquals(2, explicitLegacy[oldDate])
        assertEquals(3, explicitLegacy[overlapDate])
        assertNull(explicitLegacy[newDate])
    }

    @Test
    fun consumeAllPages_reportsCompletedAcrossMultiplePages() = runBlocking {
        val pages = mapOf<String?, PageSlice<Int>>(
            null to PageSlice(listOf(1, 2), "p2"),
            "p2" to PageSlice(listOf(3, 4), "p3"),
            "p3" to PageSlice(listOf(5), null),
        )
        val collected = mutableListOf<Int>()
        val status = consumeAllPages(
            maxPages = 5,
            fetchPage = { token -> pages.getValue(token) },
            onPage = { collected.addAll(it) },
        )
        assertTrue(status.completed)
        assertEquals(3, status.pagesRead)
        assertEquals(listOf(1, 2, 3, 4, 5), collected)
    }

    @Test
    fun consumeAllPages_reportsIncompleteWhenMaxPagesReachedWithMoreData() = runBlocking {
        val collected = mutableListOf<Int>()
        val status = consumeAllPages(
            maxPages = 2,
            fetchPage = { token ->
                when (token) {
                    null -> PageSlice(listOf(1), "p2")
                    "p2" -> PageSlice(listOf(2), "p3")
                    else -> PageSlice(listOf(3), null)
                }
            },
            onPage = { collected.addAll(it) },
        )
        assertFalse(status.completed)
        assertEquals(2, status.pagesRead)
        assertEquals(listOf(1, 2), collected)
    }
}
