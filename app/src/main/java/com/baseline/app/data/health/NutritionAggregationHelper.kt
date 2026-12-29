package com.baseline.app.data.health

data class NutritionRecordFields(
    val energyKcal: Double?,
    val proteinGrams: Double?,
    val carbsGrams: Double?,
    val fatGrams: Double?,
    val caffeineMg: Double?,
    val name: String?,
)

data class DailyNutritionAggregate(
    val caloriesKcal: Double?,
    val proteinGrams: Double?,
    val carbsGrams: Double?,
    val fatGrams: Double?,
    val caffeineMg: Double?,
    val alcoholFallbackDrinks: Double?,
)

/**
 * Pure Kotlin helper for aggregating daily NutritionRecord fields while preserving
 * the distinction between omitted/untracked fields (`null`) and explicit `0.0` entries.
 */
object NutritionAggregationHelper {

    val ALCOHOL_KEYWORDS: List<String> = listOf(
        "beer", "wine", "vodka", "whiskey", "bourbon", "scotch", "tequila",
        "gin", "rum", "cocktail", "margarita", "martini", "cider", "seltzer",
        "alcohol", "ipa", "lager", "ale", "champagne", "prosecco",
    )

    fun isAlcoholNutritionEntry(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val lower = name.lowercase()
        return ALCOHOL_KEYWORDS.any { it in lower }
    }

    /**
     * Sums finite non-negative values. Returns `null` if no record supplied a valid value,
     * and returns `0.0` if at least one record explicitly provided `0.0`.
     */
    fun sumIfAnyPresent(values: List<Double?>): Double? {
        var found = false
        var total = 0.0
        for (value in values) {
            if (value != null && value.isFinite() && value >= 0.0) {
                found = true
                total += value
            }
        }
        return if (found) total else null
    }

    fun aggregateDay(records: List<NutritionRecordFields>): DailyNutritionAggregate {
        val alcoholEntries = records.count { isAlcoholNutritionEntry(it.name) }
        return DailyNutritionAggregate(
            caloriesKcal = sumIfAnyPresent(records.map { it.energyKcal }),
            proteinGrams = sumIfAnyPresent(records.map { it.proteinGrams }),
            carbsGrams = sumIfAnyPresent(records.map { it.carbsGrams }),
            fatGrams = sumIfAnyPresent(records.map { it.fatGrams }),
            caffeineMg = sumIfAnyPresent(records.map { it.caffeineMg }),
            alcoholFallbackDrinks = if (alcoholEntries > 0) alcoholEntries.toDouble() else null,
        )
    }
}
