package com.baseline.app.data.health

import com.baseline.app.domain.LogicalClock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.roundToInt

data class MovementRhythmSummary(
    val activeHours: Int,
    val longestSedentaryMinutes: Int?,
    val hourlySteps: IntArray,
    val hourlyWorkoutMask: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MovementRhythmSummary) return false
        return activeHours == other.activeHours &&
            longestSedentaryMinutes == other.longestSedentaryMinutes &&
            hourlySteps.contentEquals(other.hourlySteps) &&
            hourlyWorkoutMask == other.hourlyWorkoutMask
    }

    override fun hashCode(): Int {
        var result = activeHours
        result = 31 * result + (longestSedentaryMinutes ?: 0)
        result = 31 * result + hourlySteps.contentHashCode()
        result = 31 * result + hourlyWorkoutMask
        return result
    }
}

/**
 * Pure-Kotlin helper that derives daily Movement Rhythm metrics from 30-minute step buckets,
 * merged workout intervals, and optional sleep wake time.
 *
 * `halfHourSteps48` is indexed `0..47` by wall-clock slot `hour * 2 + (minute / 30)` belonging
 * to the logical day `[date at cutoffHour:00, date+1 at cutoffHour:00)`.
 */
object MovementRhythmHelper {
    const val DEFAULT_ACTIVE_HOUR_STEPS = 250
    val SUPPORTED_ACTIVE_HOUR_THRESHOLDS: List<Int> = listOf(150, 200, 250, 300)
    const val MIN_WORKOUT_OVERLAP_MINUTES = 5
    const val MIN_SLOT_WORKOUT_OVERLAP_MINUTES = 2
    const val SLOTS_PER_DAY = 48
    const val HOURS_PER_DAY = 24
    const val LUMP_SUM_MIN_STEPS = 2000

    fun sanitizeThreshold(value: Int?): Int {
        return if (value != null && value in SUPPORTED_ACTIVE_HOUR_THRESHOLDS) {
            value
        } else {
            DEFAULT_ACTIVE_HOUR_STEPS
        }
    }

    fun summarizeDay(
        date: LocalDate,
        halfHourSteps48: IntArray,
        workoutIntervals: List<MergedWorkoutInterval>,
        sleepEndEpochMs: Long?,
        nowInstant: Instant,
        zoneId: ZoneId,
        cutoffHour: Int,
        activeHourStepThreshold: Int = DEFAULT_ACTIVE_HOUR_STEPS,
    ): MovementRhythmSummary? {
        require(halfHourSteps48.size == SLOTS_PER_DAY) {
            "Expected $SLOTS_PER_DAY half-hour step slots, got ${halfHourSteps48.size}"
        }
        val clampedCutoff = cutoffHour.coerceIn(0, 12)
        val totalSteps = halfHourSteps48.sumOf { it.coerceAtLeast(0).toLong() }
        if (totalSteps <= 0L && workoutIntervals.isEmpty()) {
            return null
        }

        val threshold = sanitizeThreshold(activeHourStepThreshold)
        val hourlySteps = IntArray(HOURS_PER_DAY)
        for (h in 0 until HOURS_PER_DAY) {
            hourlySteps[h] = halfHourSteps48[h * 2].coerceAtLeast(0) +
                halfHourSteps48[h * 2 + 1].coerceAtLeast(0)
        }

        val (dayStart, dayEnd) = LogicalClock.logicalDayWindow(date, zoneId, clampedCutoff)
        val hourlyWorkoutMask = computeHourlyWorkoutMask(
            date = date,
            dayStart = dayStart,
            dayEnd = dayEnd,
            workoutIntervals = workoutIntervals,
            zoneId = zoneId,
            cutoffHour = clampedCutoff,
        )
        val halfHourWorkoutMask = computeHalfHourWorkoutMask(
            date = date,
            dayStart = dayStart,
            dayEnd = dayEnd,
            workoutIntervals = workoutIntervals,
            zoneId = zoneId,
            cutoffHour = clampedCutoff,
        )

        var activeHours = 0
        for (h in 0 until HOURS_PER_DAY) {
            val workoutActive = (hourlyWorkoutMask and (1 shl h)) != 0
            if (hourlySteps[h] >= threshold || workoutActive) {
                activeHours += 1
            }
        }

        val longestSedentaryMinutes = if (isLumpSumMidnightSource(halfHourSteps48, totalSteps, workoutIntervals, clampedCutoff)) {
            null
        } else {
            computeLongestSedentaryMinutes(
                date = date,
                halfHourSteps48 = halfHourSteps48,
                halfHourWorkoutMask = halfHourWorkoutMask,
                sleepEndEpochMs = sleepEndEpochMs,
                nowInstant = nowInstant,
                zoneId = zoneId,
                cutoffHour = clampedCutoff,
                threshold = threshold,
            )
        }

        return MovementRhythmSummary(
            activeHours = activeHours,
            longestSedentaryMinutes = longestSedentaryMinutes,
            hourlySteps = hourlySteps,
            hourlyWorkoutMask = hourlyWorkoutMask,
        )
    }

    private fun isLumpSumMidnightSource(
        halfHourSteps48: IntArray,
        totalSteps: Long,
        workoutIntervals: List<MergedWorkoutInterval>,
        cutoffHour: Int,
    ): Boolean {
        if (totalSteps < LUMP_SUM_MIN_STEPS || workoutIntervals.isNotEmpty()) return false
        var nonZeroCount = 0
        var nonZeroSlot = -1
        for (s in 0 until SLOTS_PER_DAY) {
            if (halfHourSteps48[s] > 0) {
                nonZeroCount += 1
                nonZeroSlot = s
                if (nonZeroCount > 1) return false
            }
        }
        return nonZeroCount == 1 && (nonZeroSlot == 0 || nonZeroSlot == cutoffHour * 2)
    }

    private fun computeHourlyWorkoutMask(
        date: LocalDate,
        dayStart: Instant,
        dayEnd: Instant,
        workoutIntervals: List<MergedWorkoutInterval>,
        zoneId: ZoneId,
        cutoffHour: Int,
    ): Int {
        if (workoutIntervals.isEmpty()) return 0
        var mask = 0
        for (h in 0 until HOURS_PER_DAY) {
            val calendarDate = if (h < cutoffHour) date.plusDays(1) else date
            val hourStart = calendarDate.atTime(h, 0).atZone(zoneId).toInstant()
            val hourEnd = hourStart.plus(Duration.ofHours(1))
            val clippedStart = maxInstant(hourStart, dayStart)
            val clippedEnd = minInstant(hourEnd, dayEnd)
            if (!clippedEnd.isAfter(clippedStart)) continue

            var overlapSeconds = 0L
            for (interval in workoutIntervals) {
                val start = maxInstant(interval.startTime, clippedStart)
                val end = minInstant(interval.endTime, clippedEnd)
                if (end.isAfter(start)) {
                    overlapSeconds += Duration.between(start, end).seconds
                }
            }
            if (overlapSeconds >= MIN_WORKOUT_OVERLAP_MINUTES * 60L) {
                mask = mask or (1 shl h)
            }
        }
        return mask
    }

    private fun computeHalfHourWorkoutMask(
        date: LocalDate,
        dayStart: Instant,
        dayEnd: Instant,
        workoutIntervals: List<MergedWorkoutInterval>,
        zoneId: ZoneId,
        cutoffHour: Int,
    ): BooleanArray {
        val result = BooleanArray(SLOTS_PER_DAY)
        if (workoutIntervals.isEmpty()) return result
        for (s in 0 until SLOTS_PER_DAY) {
            val h = s / 2
            val min = (s % 2) * 30
            val calendarDate = if (h < cutoffHour) date.plusDays(1) else date
            val slotStart = calendarDate.atTime(h, min).atZone(zoneId).toInstant()
            val slotEnd = slotStart.plus(Duration.ofMinutes(30))
            val clippedStart = maxInstant(slotStart, dayStart)
            val clippedEnd = minInstant(slotEnd, dayEnd)
            if (!clippedEnd.isAfter(clippedStart)) continue

            var overlapSeconds = 0L
            for (interval in workoutIntervals) {
                val start = maxInstant(interval.startTime, clippedStart)
                val end = minInstant(interval.endTime, clippedEnd)
                if (end.isAfter(start)) {
                    overlapSeconds += Duration.between(start, end).seconds
                }
            }
            result[s] = overlapSeconds >= MIN_SLOT_WORKOUT_OVERLAP_MINUTES * 60L
        }
        return result
    }

    private fun computeLongestSedentaryMinutes(
        date: LocalDate,
        halfHourSteps48: IntArray,
        halfHourWorkoutMask: BooleanArray,
        sleepEndEpochMs: Long?,
        nowInstant: Instant,
        zoneId: ZoneId,
        cutoffHour: Int,
        threshold: Int,
    ): Int? {
        val cutoffSlot = cutoffHour * 2
        val minSlotSteps = maxOf(50, (threshold * 0.30).roundToInt())

        fun slotForOffset(offset: Int): Int = (cutoffSlot + offset) % SLOTS_PER_DAY
        fun offsetForSlot(slot: Int): Int = (slot - cutoffSlot + SLOTS_PER_DAY) % SLOTS_PER_DAY
        fun isMovementOffset(offset: Int): Boolean {
            val s = slotForOffset(offset)
            return halfHourSteps48[s] >= minSlotSteps || halfHourWorkoutMask[s]
        }

        val wakeOffsetFromSleep: Int? = sleepEndEpochMs?.let { ms ->
            val zoned = Instant.ofEpochMilli(ms).atZone(zoneId)
            val wakeLogicalDate = LogicalClock.logicalDate(zoned.toLocalDateTime(), cutoffHour)
            if (wakeLogicalDate == date && zoned.hour in 3..15) {
                val minuteOfDay = zoned.hour * 60 + zoned.minute
                val wakeSlot = ceil(minuteOfDay / 30.0).toInt().coerceIn(0, SLOTS_PER_DAY - 1)
                offsetForSlot(wakeSlot)
            } else {
                null
            }
        }

        var firstMovementOffset: Int? = null
        var lastMovementOffset: Int? = null
        for (offset in 0 until SLOTS_PER_DAY) {
            if (isMovementOffset(offset)) {
                if (firstMovementOffset == null) firstMovementOffset = offset
                lastMovementOffset = offset
            }
        }

        val minWakeOffset = offsetForSlot(6 * 2) // 06:00
        val maxWakeOffset = offsetForSlot(10 * 2) // 10:00
        val defaultWakeOffset = offsetForSlot(8 * 2) // 08:00
        val awakeStartOffset = wakeOffsetFromSleep
            ?: firstMovementOffset?.coerceIn(minWakeOffset, maxWakeOffset)
            ?: defaultWakeOffset

        val logicalToday = LogicalClock.logicalDate(nowInstant, zoneId, cutoffHour)
        val awakeEndOffset = when {
            date.isAfter(logicalToday) -> return null
            date == logicalToday -> {
                val nowZoned = nowInstant.atZone(zoneId)
                val nowSlot = nowZoned.hour * 2 + (nowZoned.minute / 30)
                offsetForSlot(nowSlot)
            }
            else -> {
                val minEndOffset = offsetForSlot(18 * 2) // 18:00
                val maxEndOffset = offsetForSlot(23 * 2 + 1) // 23:30
                val candidate = lastMovementOffset?.let { it + 1 } ?: maxEndOffset
                candidate.coerceIn(minEndOffset, maxEndOffset)
            }
        }

        if (awakeEndOffset <= awakeStartOffset) return null

        var maxRun = 0
        var currentRun = 0
        for (offset in awakeStartOffset until awakeEndOffset) {
            if (isMovementOffset(offset)) {
                currentRun = 0
            } else {
                currentRun += 1
                if (currentRun > maxRun) {
                    maxRun = currentRun
                }
            }
        }
        return maxRun * 30
    }

    fun recomputeActiveHours(
        hourlyStepsCsv: String?,
        hourlyWorkoutMask: Int?,
        threshold: Int,
    ): Int? {
        val hourlySteps = decodeHourlyStepsCsv(hourlyStepsCsv) ?: return null
        val mask = hourlyWorkoutMask ?: 0
        val safeThreshold = sanitizeThreshold(threshold)
        var count = 0
        for (h in 0 until HOURS_PER_DAY) {
            val workoutActive = (mask and (1 shl h)) != 0
            if (hourlySteps[h] >= safeThreshold || workoutActive) {
                count += 1
            }
        }
        return count
    }

    fun encodeHourlyStepsCsv(hourlySteps: IntArray): String {
        val out = StringBuilder(HOURS_PER_DAY * 4)
        for (h in 0 until HOURS_PER_DAY) {
            if (h > 0) out.append(',')
            val v = if (h < hourlySteps.size) hourlySteps[h].coerceAtLeast(0) else 0
            out.append(v)
        }
        return out.toString()
    }

    fun decodeHourlyStepsCsv(csv: String?): IntArray? {
        if (csv.isNullOrBlank()) return null
        val parts = csv.split(',')
        if (parts.size != HOURS_PER_DAY) return null
        val result = IntArray(HOURS_PER_DAY)
        for (h in 0 until HOURS_PER_DAY) {
            val parsed = parts[h].trim().toIntOrNull() ?: return null
            result[h] = parsed.coerceAtLeast(0)
        }
        return result
    }

    private fun maxInstant(a: Instant, b: Instant): Instant = if (a.isAfter(b)) a else b
    private fun minInstant(a: Instant, b: Instant): Instant = if (a.isBefore(b)) a else b
}
