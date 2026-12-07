package com.julien_wff.gotime

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import com.julien_wff.gotime.domain.*
import com.julien_wff.gotime.data.DeparturesMonitor
import com.julien_wff.gotime.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class JourneyViewModelsTest {
    @Test fun lineJUsesTheSameBadgeForDefaultAndCatalogueTrips() {
        val saved = Journey.Default.line
        val catalogue = saved.copy(color = "D8E580", textColor = "000000")
        assertEquals(saved.badgeColors, catalogue.badgeColors)
        assertEquals("D8E580" to "000000", catalogue.copy(reference = "STIF:Line::another:").badgeColors)
    }

    private val dispatcher = StandardTestDispatcher()
    private val models = ViewModelStore()
    private val bus = TransitLine("line:IDFM:C00042", "STIF:Line::C00042:", "42", "42", "Bus", "RATP")
    private val stop = TransitStop("stop_area:IDFM:70001", "ChÃ¢telet", "STIF:StopArea:SP:70001:")
    private val direction = TransitDirection("stop_area:IDFM:70002", "Gare de Lyon", setOf("STIF:StopArea:SP:70002:"))
    private val busJourney get() = Journey(bus, stop, direction)

    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() { models.clear(); Dispatchers.resetMain() }

    private fun <T : ViewModel> retain(model: T): T = model.also { models.put(models.keys().size.toString(), it) }

    private class Store(initial: Journey = Journey.Default) : JourneyRepository {
        val selected = MutableStateFlow(initial)
        override val journey: Flow<Journey> = selected
        var fail = false
        var writes = 0
        override suspend fun save(journey: Journey) {
            if (fail) throw IOException("disk unavailable")
            selected.value = journey
            writes++
        }
    }

    private inner class Catalogue : TransitCatalogueRepository {
        var beforeLines: suspend () -> Unit = {}
        var failDirections = false
        override suspend fun lines(): List<TransitLine> { beforeLines(); return listOf(Journey.Default.line, bus) }
        override suspend fun stops(line: TransitLine) = listOf(stop)
        override suspend fun directions(line: TransitLine): List<TransitDirection> {
            if (failDirections) throw IOException("offline")
            return listOf(direction)
        }
        override suspend fun resolveDirection(direction: TransitDirection) =
            direction.copy(references = direction.references + "STIF:StopPoint:Q:42:")
        override suspend fun canonicalStopAreaId(reference: String) = "stop_area:IDFM:${reference.split(':')[3]}"
    }

    @Test fun legacySelectionIsMappedWithoutChangingDraftOrEnablingSave() = runTest(dispatcher) {
        val legacy = busJourney.copy(stop = stop.copy(id = ""), direction = direction.copy(id = ""))
        val model = retain(SettingsViewModel(Catalogue(), Store(legacy)))
        model.open(legacy)
        model.openPicker(JourneyPicker.Stop); advanceUntilIdle()
        assertEquals(stop.id, model.state.value.selectedStopId)
        model.selectStop(stop)
        assertEquals(legacy, model.state.value.draft)
        assertFalse(model.state.value.canSave)
        model.openPicker(JourneyPicker.Direction); advanceUntilIdle()
        assertEquals(direction.id, model.state.value.selectedDirectionId)
        model.selectDirection(direction)
        assertEquals(legacy, model.state.value.draft)
        assertFalse(model.state.value.canSave)
    }

    @Test fun lineAndStopChangesInvalidateDependentChoices() = runTest(dispatcher) {
        val model = retain(SettingsViewModel(Catalogue(), Store()))
        model.open(Journey.Default)
        assertFalse(model.state.value.canSave)
        model.selectLine(bus)
        assertNull(model.state.value.stop)
        assertNull(model.state.value.direction)
        model.save()
        assertFalse(model.state.value.saving)
        model.selectStop(stop)
        model.selectDirection(direction)
        assertTrue(model.state.value.canSave)
        model.selectStop(stop.copy(id = "another"))
        assertNull(model.state.value.direction)
        assertFalse(model.state.value.canSave)
    }

    @Test fun onlySuccessfulSavePublishesResolvedJourney() = runTest(dispatcher) {
        val store = Store()
        val model = retain(SettingsViewModel(Catalogue(), store))
        model.open(Journey.Default)
        model.selectLine(bus); model.selectStop(stop); model.selectDirection(direction)
        store.fail = true
        model.save()
        advanceUntilIdle()
        assertEquals(Journey.Default, store.selected.value)
        assertNotNull(model.state.value.saveError)
        assertFalse(model.state.value.saved)
        assertTrue(model.state.value.canSave)
        store.fail = false
        model.save()
        advanceUntilIdle()
        assertEquals(bus, store.selected.value.line)
        assertTrue("STIF:StopPoint:Q:42:" in store.selected.value.direction.references)
        assertTrue(model.state.value.saved)
        assertEquals(1, store.writes)
    }

    @Test fun dismissedPickerCannotPublishLateErrors() = runTest(dispatcher) {
        val release = CompletableDeferred<Unit>()
        val catalogue = Catalogue().apply {
            beforeLines = { withContext(NonCancellable) { release.await(); throw IOException("late error") } }
        }
        val model = retain(SettingsViewModel(catalogue, Store()))
        model.open(Journey.Default)
        model.openPicker(JourneyPicker.Line)
        runCurrent()
        model.closePicker()
        model.openPicker(JourneyPicker.Stop)
        runCurrent()
        release.complete(Unit)
        advanceUntilIdle()
        assertEquals(JourneyPicker.Stop, model.state.value.picker)
        assertEquals(listOf(stop), model.state.value.stops)
        assertNull(model.state.value.error)
    }

    @Test fun pickerFailureCanBeRetriedWithoutLosingDraftOrQuery() = runTest(dispatcher) {
        val catalogue = Catalogue().apply { failDirections = true }
        val model = retain(SettingsViewModel(catalogue, Store()))
        model.open(busJourney)
        model.openPicker(JourneyPicker.Direction)
        model.search("Lyon")
        advanceUntilIdle()
        assertNotNull(model.state.value.error)
        assertEquals(busJourney, model.state.value.draft)
        catalogue.failDirections = false
        model.openPicker(JourneyPicker.Direction)
        advanceUntilIdle()
        assertNull(model.state.value.error)
        assertEquals("Lyon", model.state.value.query)
        assertEquals(listOf(direction), model.state.value.directions)
    }

    @Test fun savedJourneyChangesRefreshImmediatelyAndRestartSixtySecondCooldown() = runTest(dispatcher) {
        var now = Instant.parse("2026-11-18T17:00:00Z")
        val store = Store(busJourney)
        val requested = mutableListOf<Journey>()
        val model = retain(DeparturesViewModel(DeparturesRepository { requested += it; emptyList() }, store) { now })
        model.refresh()
        assertTrue(requested.isEmpty())
        runCurrent()
        model.refresh(); runCurrent()
        assertEquals(listOf(busJourney), requested)
        store.save(Journey.Default); runCurrent()
        assertEquals(Journey.Default, model.state.value.journey)
        assertEquals(now, model.state.value.updatedAt)
        assertEquals(now.plusSeconds(60), model.state.value.nextRefreshAt)
        model.refresh(); runCurrent()
        assertEquals(listOf(busJourney, Journey.Default), requested)
        now = now.plusSeconds(59)
        model.refresh(); runCurrent()
        assertEquals(2, requested.size)
        now = now.plusSeconds(1)
        model.refresh(); runCurrent()
        assertEquals(listOf(busJourney, Journey.Default, Journey.Default), requested)
    }

    @Test fun reopeningDuringFirstLoadImmediatelyRetriesTheCancelledRequest() = runTest(dispatcher) {
        var requests = 0
        val monitor = DeparturesMonitor(DeparturesRepository {
            if (++requests == 1) awaitCancellation()
            emptyList()
        }, scope = backgroundScope, routeScoped = true)
        val first = backgroundScope.launch { monitor.observe(busJourney).collect {} }
        runCurrent()
        first.cancelAndJoin()
        backgroundScope.launch { monitor.observe(busJourney).collect {} }
        runCurrent()
        assertEquals(2, requests)
    }

    @Test fun theBoardAndLiveTrackingShareRequestsOnlyWhenTheirRoutesMatch() = runTest(dispatcher) {
        val requests = mutableListOf<Journey>()
        var instant = Instant.parse("2026-11-18T17:00:00Z")
        val monitor = DeparturesMonitor(DeparturesRepository { requests += it; emptyList() },
            scope = backgroundScope, now = { instant }, routeScoped = true)
        val tracked = backgroundScope.launch { monitor.observe(Journey.Default).collect {} }
        val board = backgroundScope.launch { monitor.observe(busJourney).collect {} }
        runCurrent()
        assertEquals(listOf(Journey.Default, busJourney), requests)

        board.cancel()
        backgroundScope.launch { monitor.observe(Journey.Default).collect {} }
        monitor.refresh(Journey.Default)
        runCurrent()
        assertEquals(listOf(Journey.Default, busJourney), requests)
        instant = instant.plusSeconds(1)
        monitor.refresh(Journey.Default, force = true)
        runCurrent()
        assertEquals(listOf(Journey.Default, busJourney, Journey.Default), requests)
        assertEquals(instant.plusSeconds(60), monitor.state.value.nextRefreshAt)
        assertTrue(tracked.isActive)
    }

    @Test fun oldResponseCannotReplaceBoardEvenAfterSwitchingBack() = runTest(dispatcher) {
        var now = Instant.parse("2026-11-18T17:00:00Z")
        val store = Store()
        val release = CompletableDeferred<List<Departure>>()
        var attempts = 0
        val model = retain(DeparturesViewModel(DeparturesRepository {
            attempts++
            if (attempts == 1) withContext(NonCancellable) { release.await() } else emptyList()
        }, store) { now })
        runCurrent(); model.refresh(); runCurrent()
        store.save(busJourney); runCurrent()
        store.save(Journey.Default); runCurrent()
        val successfulUpdate = model.state.value.updatedAt
        val stale = Departure("old", now.plusSeconds(600), null, null, null, "", "", "", "", false, null, false)
        release.complete(listOf(stale)); advanceUntilIdle()
        assertTrue(model.state.value.departures.isEmpty())
        assertEquals(successfulUpdate, model.state.value.updatedAt)
        assertEquals(3, attempts)
    }

    @Test fun transportStepFiltersLineSelectionAndBackPreservesDraft() = runTest(dispatcher) {
        val model = retain(SettingsViewModel(Catalogue(), Store()))
        model.open(Journey.Default)
        model.openPicker(JourneyPicker.Mode); advanceUntilIdle()
        model.select("Bus")
        assertEquals(JourneyPicker.Line, model.state.value.picker)
        assertEquals("Bus", model.state.value.selectedMode)
        model.select(Journey.Default.line.id)
        assertEquals(Journey.Default.line, model.state.value.line)
        assertEquals(JourneyPicker.Line, model.state.value.picker)
        model.search("42")
        model.closePicker()
        assertEquals(JourneyPicker.Mode, model.state.value.picker)
        assertEquals("", model.state.value.query)
        assertEquals(Journey.Default, model.state.value.draft)
        model.select("Bus")
        model.select(bus.id)
        assertNull(model.state.value.picker)
        assertEquals(bus, model.state.value.line)
        assertNull(model.state.value.stop)
        assertEquals("Transilien", bus.copy(mode = "Train", network = "SNCF").transportMode())
        assertEquals("Transilien", bus.copy(mode = "Train Transilien", network = "SNCF").transportMode())
        assertEquals("RER", bus.copy(mode = "Train", network = "RER").transportMode())
    }

    @Test fun storageReadFailureDoesNotRequestDefaultJourneyAndCanRetry() = runTest(dispatcher) {
        var failing = true
        val repository = object : JourneyRepository {
            override val journey = flow {
                if (failing) throw IOException("unreadable")
                emit(busJourney)
            }
            override suspend fun save(journey: Journey) = Unit
        }
        var requests = 0
        val model = retain(DeparturesViewModel(DeparturesRepository { requests++; emptyList() }, repository))
        runCurrent(); model.refresh(); runCurrent()
        assertFalse(model.state.value.ready)
        assertNotNull(model.state.value.error)
        assertEquals(0, requests)
        failing = false
        model.retrySettings(); runCurrent()
        assertEquals(busJourney, model.state.value.journey)
        assertTrue(model.state.value.ready)
    }
}
