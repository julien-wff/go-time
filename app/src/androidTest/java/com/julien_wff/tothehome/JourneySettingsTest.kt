package com.julien_wff.tothehome

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.data.*
import com.julien_wff.tothehome.domain.*
import com.julien_wff.tothehome.ui.*
import com.julien_wff.tothehome.ui.theme.ToTheHomeTheme
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class JourneySettingsTest {
    @get:Rule val compose = createComposeRule()
    private val bus = TransitLine("line:IDFM:C00042", "STIF:Line::C00042:", "42", "Gare de Lyon", "Bus", "RATP", "00643C")
    private val stop = TransitStop("stop_area:IDFM:70001", "Châtelet", "STIF:StopArea:SP:70001:")
    private val direction = TransitDirection("stop_area:IDFM:70002", "Gare de Lyon", setOf("STIF:StopArea:SP:70002:"))
    private val busJourney get() = Journey(bus, stop, direction)

    @Test fun savedJourneySurvivesClosingAndReopeningDataStore() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "journey-${UUID.randomUUID()}.preferences_pb")
        var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val first = JourneyPreferences(PreferenceDataStoreFactory.create(scope = scope) { file })
            assertEquals(Journey.Default, first.journey.first())
            first.save(busJourney)
            assertEquals(busJourney, first.journey.first())
            scope.coroutineContext.job.cancelAndJoin()
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val reopened = JourneyPreferences(PreferenceDataStoreFactory.create(scope = scope) { file })
            assertEquals(busJourney, reopened.journey.first())
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            file.delete()
        }
    }

    @Test fun invalidStoredJourneyIsReportedInsteadOfSilentlyReset() {
        try {
            JourneyJson.decode("{}")
            fail("Invalid settings must not silently load the default journey")
        } catch (_: IOException) { }
    }

    @Test fun cataloguePaginatesAndCachesAndUsesStopAreaMonitoring() = runBlocking {
        val requests = mutableListOf<String>()
        val catalogue = PrimCatalogueRepository("synthetic") { url, _ ->
            requests += url
            when {
                "/stop_areas?" in url -> JSONObject("""{"stop_areas":[{"id":"stop_area:IDFM:71264","name":"Châtelet","label":"Châtelet (Paris)"}],"pagination":{"total_result":1}}""")
                "start_page=0" in url -> JSONObject("""{"lines":[{"id":"line:IDFM:C01739","name":"J","code":"J","commercial_mode":{"name":"Transilien"},"physical_modes":[{"id":"physical_mode:Train"}]}],"pagination":{"total_result":2}}""")
                else -> JSONObject("""{"lines":[{"id":"line:IDFM:C00042","name":"Bus 42","code":"42","commercial_mode":{"name":"Bus"}}],"pagination":{"total_result":2}}""")
            }
        }
        val lines = catalogue.lines()
        assertEquals(2, lines.size)
        assertTrue(lines.single { it.code == "J" }.rail)
        assertEquals("STIF:Line::C00042:", lines.single { it.code == "42" }.reference)
        catalogue.lines()
        assertEquals(2, requests.size)
        val station = catalogue.stops(lines.first()).single()
        assertEquals("STIF:StopArea:SP:71264:", station.monitoringRef)
        assertTrue(requests.last().contains("line%3AIDFM%3A"))
    }

    @Test fun mainTerminiAreDeduplicatedAndMappedAcrossStopHierarchy() = runBlocking {
        val catalogue = PrimCatalogueRepository("synthetic") { url, key ->
            if (key != null) JSONObject("""{"routes":[
                {"direction":{"id":"stop_area:IDFM:70002","name":"Gare de Lyon (Paris)","stop_area":{"name":"Gare de Lyon"}}},
                {"direction":{"id":"stop_area:IDFM:70002","name":"Gare de Lyon (Paris)"}}
            ],"pagination":{"total_result":2}}""") else {
                assertTrue(url.contains("zdcid%3D%2770002%27"))
                val record = if ("offset=0" in url) """{"zdcid":"70002","zdaid":"47898","arrid":"22141"}"""
                    else """{"zdcid":"70002","zdaid":"47898","arrid":"22142"}"""
                JSONObject("""{"results":[$record],"total_count":2}""")
            }
        }
        val destinations = catalogue.directions(bus)
        assertEquals(1, destinations.size)
        val mapped = catalogue.resolveDirection(destinations.single())
        assertEquals(setOf("STIF:StopArea:SP:70002:", "STIF:StopArea:SP:47898:",
            "STIF:StopPoint:Q:22141:", "STIF:StopPoint:Q:22142:"), mapped.references)
    }

    @Test fun legacyIdentityUsesVerifiedParentAndCachesIt() = runBlocking {
        var requests = 0
        val catalogue = PrimCatalogueRepository("synthetic") { url, key ->
            requests++
            assertNull(key)
            assertTrue(url.contains("zdaid%3D%2747898%27"))
            assertTrue(url.contains("group_by=zdcid"))
            JSONObject("""{"results":[{"zdcid":"65669"}],"total_count":1}""")
        }
        assertEquals("stop_area:IDFM:65669", catalogue.canonicalStopAreaId("STIF:StopArea:SP:47898:"))
        catalogue.canonicalStopAreaId("STIF:StopArea:SP:47898:")
        assertEquals(1, requests)
        val ambiguous = PrimCatalogueRepository("synthetic") { _, _ ->
            JSONObject("""{"results":[{"zdcid":"1"},{"zdcid":"2"}],"total_count":2}""")
        }
        try {
            ambiguous.canonicalStopAreaId("STIF:StopArea:SP:47898:")
            fail("An ambiguous identity must not mark the wrong choice")
        } catch (_: IOException) { }
    }

    @Test fun selectedLineAndExactTerminusFilterAllModesWithoutNameCollisions() {
        val now = Instant.parse("2026-11-18T17:00:00Z")
        for (mode in listOf("Transilien", "Métro", "Tramway", "Bus")) {
            val selection = busJourney.copy(line = bus.copy(mode = mode, rail = mode == "Transilien"),
                direction = direction.copy(references = direction.references + "STIF:StopPoint:Q:22141:"))
            fun visit(id: String, line: String, terminus: String) = JSONObject("""
                {"RecordedAtTime":"$now","MonitoredVehicleJourney":{
                    "LineRef":{"value":"$line"},"DestinationRef":{"value":"$terminus"},
                    "DestinationName":[{"value":"Gare de Lyon"}],
                    "FramedVehicleJourneyRef":{"DatedVehicleJourneyRef":"$id"},
                    "MonitoredCall":{"ExpectedDepartureTime":"2026-11-18T17:05:00Z"}}}
            """)
            val visits = JSONArray().put(visit("right", bus.reference, "STIF:StopPoint:Q:22141:"))
                .put(visit("other-line", Journey.Default.line.reference, "STIF:StopPoint:Q:22141:"))
                .put(visit("same-name-wrong-stop", bus.reference, "STIF:StopPoint:Q:99999:"))
            val json = JSONObject().put("Siri", JSONObject().put("ServiceDelivery", JSONObject()
                .put("StopMonitoringDelivery", JSONArray().put(JSONObject().put("Status", true).put("MonitoredStopVisit", visits)))))
            assertEquals(listOf("right"), PrimParser.parse(json.toString(), now, selection).map { it.id })
        }
    }

    @Test fun userCanSearchSaveAndReturnToTheUpdatedBoard() {
        val selected = MutableStateFlow(Journey.Default)
        val repository = object : JourneyRepository {
            override val journey = selected
            override suspend fun save(journey: Journey) { selected.value = journey }
        }
        val catalogue = object : TransitCatalogueRepository {
            override suspend fun lines() = listOf(Journey.Default.line, bus, bus.copy(id = "line:IDFM:C00043", network = "Autre réseau"))
            override suspend fun stops(line: TransitLine) = listOf(stop)
            override suspend fun directions(line: TransitLine) = listOf(direction)
            override suspend fun resolveDirection(direction: TransitDirection) = direction
            override suspend fun canonicalStopAreaId(reference: String) = "stop_area:IDFM:${reference.split(':')[3]}"
        }
        val board = DeparturesViewModel(DeparturesRepository { emptyList() }, repository)
        val settings = SettingsViewModel(catalogue, repository)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { ToTheHomeTheme { AppRoute(board, settings) } }
        compose.onNodeWithContentDescription("Paramètres").performClick()
        compose.onNodeWithContentDescription("Modifier le trajet").performClick()
        compose.onNodeWithText("Enregistrer").assertIsNotEnabled()
        compose.onNodeWithText("Ligne").performClick()
        compose.onNodeWithText("Choisir un transport").assertIsDisplayed()
        compose.onNodeWithTag("journey_search").assertDoesNotExist()
        compose.onNodeWithText("Bus").performClick()
        compose.onNodeWithText("Transilien J").assertDoesNotExist()
        compose.onNodeWithTag("journey_search").performTextInput("bus 42 ratp")
        compose.onNodeWithText("Autre réseau").assertDoesNotExist()
        compose.onNodeWithText("Bus 42").performClick()
        compose.onNodeWithText("Enregistrer").assertIsNotEnabled()
        compose.onNodeWithText("Station ou arrêt").performClick()
        compose.onNodeWithTag("journey_search").performTextInput("chatelet")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("journey_search").assertTextContains("chatelet")
        compose.onNodeWithText("Châtelet").performClick()
        compose.onNodeWithText("Direction").performClick()
        compose.onNodeWithTag("journey_search").performTextInput("lyon")
        compose.onNodeWithText("Gare de Lyon").performClick()
        compose.onNodeWithText("Enregistrer").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.onNodeWithText("Châtelet").assertIsDisplayed()
        compose.onNodeWithText("Gare de Lyon").assertIsDisplayed()
        compose.onNodeWithText("Asnières-sur-Seine").assertDoesNotExist()
        compose.runOnIdle { assertEquals(busJourney, selected.value) }
    }

    @Test fun settingsStatesRemainReadableAndCaptureForReview() {
        val state = mutableStateOf(SettingsState(Journey.Default, Journey.Default.line, Journey.Default.stop, Journey.Default.direction))
        val dark = mutableStateOf(false)
        compose.setContent { ToTheHomeTheme(dark.value) { SettingsScreen(state.value, {}, {}, {}, {}, {}) } }
        fun capture(name: String) {
            compose.waitForIdle()
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val file = File(context.getExternalFilesDir(null), "$name.png")
            file.outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        compose.onNodeWithText("Enregistrer").assertIsNotEnabled()
        capture("settings-light")
        compose.runOnIdle { state.value = state.value.copy(picker = JourneyPicker.Mode, lines = listOf(
            Journey.Default.line, bus, bus.copy(id = "metro", mode = "Métro"),
            bus.copy(id = "tram", mode = "Tramway"), bus.copy(id = "rer", mode = "RER"))) }
        compose.onNodeWithText("Bus").assertIsDisplayed()
        compose.onNodeWithText("Transilien").assertIsDisplayed()
        capture("settings-modes-light")
        compose.runOnIdle { state.value = state.value.copy(picker = JourneyPicker.Line, lines = listOf(Journey.Default.line, bus)) }
        capture("settings-lines-light")
        compose.runOnIdle { state.value = state.value.copy(picker = JourneyPicker.Stop,
            stop = stop.copy(id = ""), stops = listOf(stop), selectedStopId = stop.id) }
        compose.onNodeWithText("Châtelet").assertIsSelected()
        capture("settings-stop-selection-light")
        compose.runOnIdle { state.value = state.value.copy(query = "absent") }
        compose.onNodeWithText("Aucun résultat").assertIsDisplayed()
        capture("settings-empty-light")
        compose.runOnIdle { state.value = state.value.copy(query = "", error = "Vérifiez votre connexion et réessayez.") }
        compose.onNodeWithText("Réessayer").assertIsDisplayed()
        capture("settings-error-light")
        compose.runOnIdle { dark.value = true; state.value = SettingsState(busJourney, bus, stop, direction) }
        capture("settings-dark")
        compose.runOnIdle { state.value = state.value.copy(picker = JourneyPicker.Mode, lines = listOf(Journey.Default.line, bus,
            bus.copy(id = "metro", mode = "Métro"), bus.copy(id = "tram", mode = "Tramway"), bus.copy(id = "rer", mode = "RER"))) }
        capture("settings-modes-dark")
    }
}
