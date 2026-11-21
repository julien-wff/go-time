package com.julien_wff.tothehome.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.julien_wff.tothehome.domain.Departure
import com.julien_wff.tothehome.domain.DeparturesRepository
import com.julien_wff.tothehome.domain.Journey
import com.julien_wff.tothehome.domain.JourneyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant

data class DeparturesState(
    val departures: List<Departure> = emptyList(),
    val refreshing: Boolean = false,
    val updatedAt: Instant? = null,
    val error: String? = null,
    val nextRefreshAt: Instant? = null,
    val journey: Journey = Journey.Default,
    val ready: Boolean = true,
)

class DeparturesViewModel(
    private val repository: DeparturesRepository,
    private val journeys: JourneyRepository? = null,
    private val now: () -> Instant = Instant::now,
) : ViewModel() {
    private val mutableState = MutableStateFlow(DeparturesState(ready = journeys == null))
    val state = mutableState.asStateFlow()
    private var lastAttempt: Instant? = null
    private var refreshJob: Job? = null
    private var settingsJob: Job? = null
    private var generation = 0L

    init {
        retrySettings()
    }

    fun retrySettings() {
        if (journeys == null || settingsJob?.isActive == true) return
        mutableState.value = mutableState.value.copy(error = null)
        settingsJob = viewModelScope.launch {
            try {
                journeys.journey.collect { journey ->
                    if (!mutableState.value.ready || mutableState.value.journey != journey) {
                        val changed = mutableState.value.ready
                        generation++
                        refreshJob?.cancel()
                        lastAttempt = null
                        mutableState.value = DeparturesState(journey = journey)
                        if (changed) refresh()
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                generation++
                refreshJob?.cancel()
                mutableState.value = mutableState.value.copy(ready = false, refreshing = false,
                    error = "Impossible de charger le trajet enregistré. Réessayez pour retrouver vos paramètres.")
            }
        }
    }

    fun refresh() {
        val current = mutableState.value
        if (!current.ready || current.refreshing) return
        if (lastAttempt?.plusSeconds(60)?.isAfter(now()) == true) return
        lastAttempt = now()
        val requestGeneration = generation
        mutableState.value = current.copy(refreshing = true, nextRefreshAt = lastAttempt?.plusSeconds(60))
        refreshJob = viewModelScope.launch {
            try {
                val rows = repository.fetch(current.journey)
                if (requestGeneration != generation) return@launch
                mutableState.value = DeparturesState(rows, updatedAt = now(),
                    nextRefreshAt = lastAttempt?.plusSeconds(60), journey = current.journey)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (requestGeneration != generation) return@launch
                mutableState.value = mutableState.value.copy(refreshing = false,
                    error = if (error is IOException && (error.message?.startsWith("Accès") == true ||
                        error.message?.startsWith("Limite") == true)) error.message else
                        "Impossible d'actualiser les horaires. Vérifiez votre connexion ou réessayez plus tard.")
            }
        }
    }
}
