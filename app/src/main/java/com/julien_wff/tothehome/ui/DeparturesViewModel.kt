package com.julien_wff.tothehome.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.julien_wff.tothehome.data.DeparturesMonitor
import com.julien_wff.tothehome.domain.DepartureBoardState
import com.julien_wff.tothehome.domain.DeparturesRepository
import com.julien_wff.tothehome.domain.JourneyRepository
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
    fun refresh() = monitor.refresh()
    fun retrySettings() = monitor.retrySettings()
}
