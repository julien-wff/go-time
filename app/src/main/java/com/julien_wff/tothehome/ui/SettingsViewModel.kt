package com.julien_wff.tothehome.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.julien_wff.tothehome.domain.*
import com.julien_wff.tothehome.data.TripsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.util.Locale

enum class JourneyPicker { Mode, Line, Stop, Direction }

internal fun TransitLine.transportMode(): String = when (mode.lowercase(Locale.ROOT)) {
    "train", "transilien", "train transilien" -> if (network.contains("RER", ignoreCase = true)) "RER" else "Transilien"
    "metro", "métro" -> "Métro"
    "tram", "tramway" -> "Tramway"
    else -> mode.ifBlank { "Autres transports" }
}

data class SettingsState(
    val original: Journey? = null,
    val line: TransitLine? = null,
    val stop: TransitStop? = null,
    val direction: TransitDirection? = null,
    val picker: JourneyPicker? = null,
    val selectedMode: String? = null,
    val query: String = "",
    val lines: List<TransitLine> = emptyList(),
    val stops: List<TransitStop> = emptyList(),
    val directions: List<TransitDirection> = emptyList(),
    val selectedStopId: String? = null,
    val selectedDirectionId: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val saveError: String? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val tripId: String? = null,
    val originalTrip: SavedTrip? = null,
    val tripName: String = "",
    val routine: WorkRoutine = WorkRoutine(),
) {
    val draft: Journey? get() = line?.let { l -> stop?.let { s -> direction?.let { Journey(l, s, it) } } }
    val canSave: Boolean get() = !saving && draft != null &&
        (!routine.enabled || ((routine.location != null || routine.placeId != null) && routine.days.isNotEmpty())) &&
        (draft != original || originalTrip?.let { it.name != tripName.trim() || it.routine != routine } == true)
}

class SettingsViewModel(
    private val catalogue: TransitCatalogueRepository,
    private val journeys: JourneyRepository,
    private val trips: TripsStore? = null,
) : ViewModel() {
    private val mutableState = MutableStateFlow(SettingsState())
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null
    private var saveJob: Job? = null

    fun open(journey: Journey) {
        close()
        mutableState.value = SettingsState(journey, journey.line, journey.stop, journey.direction)
    }

    fun openTrip(trip: SavedTrip?) {
        close()
        val journey = trip?.journey
        mutableState.value = SettingsState(journey, journey?.line, journey?.stop, journey?.direction,
            tripId = trip?.id ?: java.util.UUID.randomUUID().toString(), originalTrip = trip,
            tripName = trip?.name.orEmpty(), routine = trip?.routine ?: WorkRoutine())
    }

    fun nameTrip(name: String) {
        if (!state.value.saving) mutableState.value = state.value.copy(tripName = name)
    }

    fun editRoutine(edit: (WorkRoutine) -> WorkRoutine) {
        if (!state.value.saving) mutableState.value = state.value.copy(routine = edit(state.value.routine))
    }

    fun close() {
        loadJob?.cancel()
        saveJob?.cancel()
        mutableState.value = SettingsState()
    }

    fun openPicker(picker: JourneyPicker) {
        val current = mutableState.value
        if (current.saving || (current.line == null && picker in setOf(JourneyPicker.Stop, JourneyPicker.Direction)) ||
            (picker == JourneyPicker.Direction && current.stop == null)) return
        loadJob?.cancel()
        mutableState.value = current.copy(picker = picker, query = if (current.picker == picker) current.query else "",
            loading = true, error = null)
        loadJob = viewModelScope.launch {
            try {
                when (picker) {
                    JourneyPicker.Mode, JourneyPicker.Line -> {
                        val lines = catalogue.lines()
                        currentCoroutineContext().ensureActive()
                        mutableState.value = mutableState.value.copy(lines = lines, loading = false)
                    }
                    JourneyPicker.Stop -> {
                        val stops = catalogue.stops(requireNotNull(current.line))
                        val selectedId = current.stop?.let { it.id.ifBlank { catalogue.canonicalStopAreaId(it.monitoringRef) } }
                        currentCoroutineContext().ensureActive()
                        mutableState.value = mutableState.value.copy(stops = stops, selectedStopId = selectedId, loading = false)
                    }
                    JourneyPicker.Direction -> {
                        val directions = catalogue.directions(requireNotNull(current.line))
                        val selectedId = current.direction?.let {
                            it.id.ifBlank { catalogue.canonicalStopAreaId(it.references.first()) }
                        }
                        currentCoroutineContext().ensureActive()
                        mutableState.value = mutableState.value.copy(directions = directions, selectedDirectionId = selectedId, loading = false)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                mutableState.value = mutableState.value.copy(loading = false, error = message(error,
                    "Impossible de charger les choix. Vérifiez votre connexion et réessayez."))
            }
        }
    }

    fun closePicker() {
        if (mutableState.value.picker == JourneyPicker.Line && mutableState.value.selectedMode != null) {
            mutableState.value = mutableState.value.copy(picker = JourneyPicker.Mode, query = "", error = null)
            return
        }
        dismissPicker()
    }

    private fun dismissPicker() {
        loadJob?.cancel()
        mutableState.value = mutableState.value.copy(picker = null, loading = false, error = null, query = "")
    }

    fun search(query: String) {
        mutableState.value = mutableState.value.copy(query = query)
    }

    fun select(id: String) {
        val current = mutableState.value
        if (current.loading || current.saving) return
        when (current.picker) {
            JourneyPicker.Mode -> if (current.lines.any { it.transportMode() == id }) {
                mutableState.value = current.copy(picker = JourneyPicker.Line, selectedMode = id, query = "")
            }
            JourneyPicker.Line -> current.lines.find { it.id == id &&
                (current.selectedMode == null || it.transportMode() == current.selectedMode) }?.let(::selectLine)
            JourneyPicker.Stop -> current.stops.find { it.id == id }?.let(::selectStop)
            JourneyPicker.Direction -> current.directions.find { it.id == id }?.let(::selectDirection)
            null -> Unit
        }
    }

    fun selectLine(line: TransitLine) {
        if (mutableState.value.saving) return
        dismissPicker()
        val current = mutableState.value
        mutableState.value = if (line.id == current.line?.id) current else
            current.copy(line = line, stop = null, direction = null, stops = emptyList(), directions = emptyList(),
                selectedStopId = null, selectedDirectionId = null, saveError = null)
    }

    fun selectStop(stop: TransitStop) {
        if (mutableState.value.saving) return
        dismissPicker()
        val current = mutableState.value
        mutableState.value = if (stop.id == (current.selectedStopId ?: current.stop?.id)) current else
            current.copy(stop = stop, direction = null, selectedStopId = stop.id, selectedDirectionId = null, saveError = null)
    }

    fun selectDirection(direction: TransitDirection) {
        if (mutableState.value.saving) return
        dismissPicker()
        val current = mutableState.value
        if (direction.id != (current.selectedDirectionId ?: current.direction?.id)) {
            mutableState.value = current.copy(direction = direction, selectedDirectionId = direction.id, saveError = null)
        }
    }

    fun save() {
        val current = mutableState.value
        if (!current.canSave) return
        val draft = current.draft ?: return
        mutableState.value = current.copy(saving = true, saveError = null)
        saveJob = viewModelScope.launch {
            try {
                val resolved = if (draft == current.original) draft
                    else draft.copy(direction = catalogue.resolveDirection(draft.direction))
                if (trips != null && current.tripId != null) {
                    trips.save(SavedTrip(current.tripId, resolved, current.tripName.trim(), current.routine),
                        adding = current.originalTrip == null)
                } else journeys.save(resolved)
                currentCoroutineContext().ensureActive()
                mutableState.value = mutableState.value.copy(saving = false, saved = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                mutableState.value = mutableState.value.copy(saving = false, saveError = message(error,
                    "Impossible d'enregistrer le trajet. Vos paramètres précédents sont conservés. Réessayez."))
            }
        }
    }

    private fun message(error: Exception, fallback: String): String =
        error.message?.takeIf { error is IOException && (it.startsWith("Accès") ||
            it.startsWith("Limite") || it.startsWith("Le service") || it.startsWith("Le terminus")) } ?: fallback
}
