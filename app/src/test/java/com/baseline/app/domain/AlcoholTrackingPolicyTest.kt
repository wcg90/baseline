package com.baseline.app.domain

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.scoring.AlcoholTrackingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class AlcoholTrackingPolicyTest {

    @Test
    fun resolveStartDate_prefersConfiguredDateOverEarliestLogged() {
        val days = listOf(
            DailyMetricSnapshot(dateIso = "2026-10-05", alcoholDrinks = 2.0),
            DailyMetricSnapshot(dateIso = "2026-10-10", alcoholDrinks = 1.0),
        )
        val resolved = AlcoholTrackingPolicy.resolveStartDate(days, "2026-10-01")
        assertEquals(LocalDate.of(2026, 10, 1), resolved)
    }

    @Test
    fun resolveStartDate_fallsBackToEarliestLoggedDrinkWhenUnconfigured() {
        val days = listOf(
            DailyMetricSnapshot(dateIso = "2026-10-01", steps = 5000L),
            DailyMetricSnapshot(dateIso = "2026-10-08", alcoholDrinks = 3.0),
            DailyMetricSnapshot(dateIso = "2026-10-05", alcoholDrinks = 1.0),
        )
        assertEquals(LocalDate.of(2026, 10, 5), AlcoholTrackingPolicy.resolveStartDate(days, null))
        assertEquals(LocalDate.of(2026, 10, 5), AlcoholTrackingPolicy.resolveStartDate(days, "   "))
    }

    @Test
    fun resolveStartDate_ignoresMalformedConfiguredDateAndReturnsNullWhenNoLogs() {
        val withNoLogs = listOf(
            DailyMetricSnapshot(dateIso = "2026-10-01", steps = 5000L),
        )
        assertNull(AlcoholTrackingPolicy.resolveStartDate(withNoLogs, null))
        assertNull(AlcoholTrackingPolicy.resolveStartDate(withNoLogs, "not-a-date"))

        val withLog = listOf(
            DailyMetricSnapshot(dateIso = "2026-10-04", alcoholDrinks = 1.0),
        )
        assertEquals(LocalDate.of(2026, 10, 4), AlcoholTrackingPolicy.resolveStartDate(withLog, "bad"))
    }

    @Test
    fun effectiveAlcoholDrinks_distinguishesPreTrackingNullFromPostTrackingZero() {
        val start = LocalDate.of(2026, 10, 5)
        val preTrackedDay = DailyMetricSnapshot(dateIso = "2026-10-04", steps = 6000L)
        val preExplicitZero = DailyMetricSnapshot(dateIso = "2026-10-03", alcoholDrinks = 0.0)
        val postTrackedDay = DailyMetricSnapshot(dateIso = "2026-10-05", steps = 7000L)
        val postPlaceholder = DailyMetricSnapshot(dateIso = "2026-10-06")
        val postLoggedDrink = DailyMetricSnapshot(dateIso = "2026-10-07", alcoholDrinks = 2.0)

        assertNull(AlcoholTrackingPolicy.effectiveAlcoholDrinks(preTrackedDay, start))
        assertEquals(0.0, AlcoholTrackingPolicy.effectiveAlcoholDrinks(preExplicitZero, start)!!, 1e-6)
        assertEquals(0.0, AlcoholTrackingPolicy.effectiveAlcoholDrinks(postTrackedDay, start)!!, 1e-6)
        assertNull(AlcoholTrackingPolicy.effectiveAlcoholDrinks(postPlaceholder, start))
        assertEquals(2.0, AlcoholTrackingPolicy.effectiveAlcoholDrinks(postLoggedDrink, start)!!, 1e-6)
        assertNull(AlcoholTrackingPolicy.effectiveAlcoholDrinks(postTrackedDay, null))
    }
}
