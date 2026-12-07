package com.julien_wff.gotime.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.julien_wff.gotime.data.DeparturesMonitor
import com.julien_wff.gotime.domain.DepartureBoardState
import com.julien_wff.gotime.domain.DeparturesRepository
import com.julien_wff.gotime.domain.JourneyRepository
import java.time.Instant

typealias DeparturesState = DepartureBoardState

class DeparturesViewModel(
    repository: DeparturesRepository? = null,
    journeys: JourneyRepository? = null,
    shared: DeparturesMonitor? = null,
    now: () -> Instant = Instant::now,
) : ViewModel() {
    private val monitor = shared ?: DeparturesMonitor(requireNotNull(repository), journeys, viewModelScope, now)
    val state = monitor.state
    fun refresh(force: Boolean = false) = monitor.refresh(force)
    fun retrySettings() = monitor.retrySettings()
}
