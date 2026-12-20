package com.baseline.app.domain.model

/** Daily rollup of Valence check-ins (read-only cache, 1.0–6.0 scales). */
data class MoodDaySnapshot(
    val dateIso: String,
    val avgPleasantness: Double,
    val avgEnergy: Double,
    val checkInCount: Int,
    val dominantQuadrant: String,
    val lowPleasantnessCount: Int,
)

/** Regimen habit metadata (read-only cache). */
data class HabitInfo(
    val habitId: Long,
    val name: String,
    val type: String,
    val frequencyType: String,
    val isArchived: Boolean,
    val earliestLoggedDateIso: String?,
    val hiddenInImpacts: Boolean = false,
    val sourceExportedAtMs: Long = 0L,
)

/** One logged habit day from the Regimen backup. */
data class HabitLogDay(
    val habitId: Long,
    val dateIso: String,
    val completed: Boolean,
    val value: Double,
)
