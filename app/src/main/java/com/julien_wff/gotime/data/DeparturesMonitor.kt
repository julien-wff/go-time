package com.julien_wff.gotime.data

import com.julien_wff.gotime.domain.DepartureBoardState
import com.julien_wff.gotime.domain.DeparturesRepository
import com.julien_wff.gotime.domain.JourneyRepository
import com.julien_wff.gotime.domain.Journey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.time.Instant

class DeparturesMonitor(
    private val repository: DeparturesRepository,
    private val journeys: JourneyRepository? = null,
    private val scope: CoroutineScope,
    private val now: () -> Instant = Instant::now,
    private val routeScoped: Boolean = false,
) {
    private val mutableState = MutableStateFlow(DepartureBoardState(ready = journeys == null))
    val state = mutableState.asStateFlow()
    private var lastAttempt: Instant? = null
    private var refreshJob: Job? = null
    private var settingsJob: Job? = null
    private var generation = 0L
    private data class RouteKey(val line: String, val stop: String, val directions: Set<String>)
    private class RouteBoard(journey: Journey) {
        val state = MutableStateFlow(DepartureBoardState(journey = journey))
        var users = 0
        var job: Job? = null
    }
    private val boards = mutableMapOf<RouteKey, RouteBoard>()

    private fun Journey.key() = RouteKey(line.reference, stop.monitoringRef, direction.references)

    private fun board(journey: Journey): RouteBoard {
        val key = journey.key()
        boards.entries.removeAll { (other, board) ->
            other != key && board.users == 0 &&
                board.state.value.nextRefreshAt?.plusSeconds(120)?.isAfter(now()) != true
        }
        return boards.getOrPut(key) { RouteBoard(journey) }
    }

    fun observe(journey: Journey, refreshOnStart: Boolean = false): Flow<DepartureBoardState> = flow {
        val board = board(journey)
        board.users++
        try {
            refresh(journey, force = refreshOnStart)
            board.state.collect { emit(it.copy(journey = journey)) }
        } finally {
            board.users--
            if (board.users == 0 && board.state.value.refreshing) {
                board.job?.cancel()
                board.state.value = board.state.value.copy(refreshing = false, nextRefreshAt = null)
            }
        }
    }

    fun refresh(journey: Journey, force: Boolean = false) {
        val board = board(journey)
        val current = board.state.value
        val attempt = now()
        if (current.refreshing || !force && current.nextRefreshAt?.isAfter(attempt) == true) return
        board.state.value = current.copy(refreshing = true, nextRefreshAt = attempt.plusSeconds(60))
        board.job = scope.launch {
            val result = fetch(current)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            board.state.value = result.copy(nextRefreshAt = attempt.plusSeconds(60))
            val selected = mutableState.value.journey
            if (selected.key() == journey.key()) mutableState.value = board.state.value.copy(journey = selected)
        }
    }

    init {
        retrySettings()
    }

    fun retrySettings() {
        if (journeys == null || settingsJob?.isActive == true) return
        mutableState.value = mutableState.value.copy(error = null)
        settingsJob = scope.launch {
            try {
                journeys.journey.collect { journey ->
                    if (!mutableState.value.ready || mutableState.value.journey != journey) {
                        val changed = mutableState.value.ready
                        generation++
                        refreshJob?.cancel()
                        lastAttempt = null
                        mutableState.value = if (routeScoped) board(journey).state.value.copy(journey = journey)
                            else DepartureBoardState(journey = journey)
                        if (changed && !routeScoped) refresh()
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

    fun refresh(force: Boolean = false) {
        val current = mutableState.value
        if (routeScoped) {
            if (current.ready) refresh(current.journey, force)
            return
        }
        if (!current.ready || current.refreshing) return
        if (!force && lastAttempt?.plusSeconds(60)?.isAfter(now()) == true) return
        lastAttempt = now()
        val requestGeneration = generation
        mutableState.value = current.copy(refreshing = true, nextRefreshAt = lastAttempt?.plusSeconds(60))
        val request = mutableState.value
        refreshJob = scope.launch {
            val result = fetch(request)
            if (requestGeneration == generation) mutableState.value = result
        }
    }

    private suspend fun fetch(current: DepartureBoardState): DepartureBoardState =
        try {
            current.copy(departures = repository.fetch(current.journey), updatedAt = now(), refreshing = false, error = null)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            current.copy(refreshing = false,
                    error = if (error is IOException && (error.message?.startsWith("Accès") == true ||
                        error.message?.startsWith("Limite") == true)) error.message else
                        "Impossible d'actualiser les horaires. Vérifiez votre connexion ou réessayez plus tard.")
        }
}
