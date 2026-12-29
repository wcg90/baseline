package com.baseline.app.data.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NutritionAggregationHelperTest {

    @Test
    fun sumIfAnyPresent_distinguishesExplicitZeroFromAllNull() {
        assertNull(NutritionAggregationHelper.sumIfAnyPresent(emptyList()))
        assertNull(NutritionAggregationHelper.sumIfAnyPresent(listOf(null, null)))
        assertEquals(0.0, NutritionAggregationHelper.sumIfAnyPresent(listOf(null, 0.0))!!, 1e-6)
        assertEquals(42.5, NutritionAggregationHelper.sumIfAnyPresent(listOf(10.0, null, 32.5))!!, 1e-6)
    }

    @Test
    fun aggregateDay_preservesZeroMacroAndLeavesOmittedMacrosNull() {
        val agg = NutritionAggregationHelper.aggregateDay(
            listOf(
                NutritionRecordFields(
                    energyKcal = 0.0,
                    proteinGrams = 0.0,
                    carbsGrams = null,
                    fatGrams = null,
                    caffeineMg = 95.0,
                    name = "Black Coffee",
                ),
            ),
        )
        assertEquals(0.0, agg.caloriesKcal!!, 1e-6)
        assertEquals(0.0, agg.proteinGrams!!, 1e-6)
        assertNull(agg.carbsGrams)
        assertNull(agg.fatGrams)
        assertEquals(95.0, agg.caffeineMg!!, 1e-6)
        assertNull(agg.alcoholFallbackDrinks)
    }

    @Test
    fun aggregateDay_ignoresNonFiniteAndNegativeValues() {
        val agg = NutritionAggregationHelper.aggregateDay(
            listOf(
                NutritionRecordFields(
                    energyKcal = Double.NaN,
                    proteinGrams = -5.0,
                    carbsGrams = Double.POSITIVE_INFINITY,
                    fatGrams = 12.0,
                    caffeineMg = 0.0,
                    name = "Test",
                ),
            ),
        )
        assertNull(agg.caloriesKcal)
        assertNull(agg.proteinGrams)
        assertNull(agg.carbsGrams)
        assertEquals(12.0, agg.fatGrams!!, 1e-6)
        assertEquals(0.0, agg.caffeineMg!!, 1e-6)
    }

    @Test
    fun aggregateDay_detectsAlcoholKeywordsWithoutInventingZero() {
        val withDrinks = NutritionAggregationHelper.aggregateDay(
            listOf(
                NutritionRecordFields(150.0, null, null, null, null, "Craft IPA"),
                NutritionRecordFields(120.0, null, null, null, null, "Red Wine"),
                NutritionRecordFields(400.0, 30.0, null, null, null, "Chicken Salad"),
            ),
        )
        assertEquals(2.0, withDrinks.alcoholFallbackDrinks!!, 1e-6)

        val noDrinks = NutritionAggregationHelper.aggregateDay(
            listOf(
                NutritionRecordFields(400.0, 30.0, null, null, null, "Chicken Salad"),
            ),
        )
        assertNull(noDrinks.alcoholFallbackDrinks)
    }
}
