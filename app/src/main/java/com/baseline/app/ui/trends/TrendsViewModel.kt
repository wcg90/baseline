package com.baseline.app.ui.trends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.model.DailyMetricSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

enum class TrendRange(val label: String, val days: Int) {
    D14("14D", 14),
    D30("30D", 30),
    D90("90D", 90),
}

data class TrendsUiState(
    val range: TrendRange = TrendRange.D30,
    val days: List<DailyMetricSnapshot> = emptyList(),
    val showBodyFatOverlay: Boolean = false,
    val showBpAmPmSplit: Boolean = true,
)

class TrendsViewModel(
    repository: BaselineRepository,
) : ViewModel() {
    private val selectedRange = MutableStateFlow(TrendRange.D30)
    private val showBodyFat = MutableStateFlow(false)
    private val showBpSplit = MutableStateFlow(true)

    val uiState: StateFlow<TrendsUiState> = combine(
        repository.allDaysFlow,
        selectedRange,
        showBodyFat,
        showBpSplit,
    ) { allDays, range, bodyFat, bpSplit ->
        val sorted = allDays.sortedBy { it.date }
        val slice = sorted.takeLast(range.days)
        TrendsUiState(
            range = range,
            days = slice,
            showBodyFatOverlay = bodyFat,
            showBpAmPmSplit = bpSplit,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TrendsUiState(),
    )

    fun setRange(range: TrendRange) {
        selectedRange.value = range
    }

    fun toggleBodyFatOverlay() {
        showBodyFat.update { !it }
    }

    fun toggleBpAmPmSplit() {
        showBpSplit.update { !it }
    }
}
