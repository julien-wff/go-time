package com.julien_wff.gotime

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.gotime.data.PrimParser
import com.julien_wff.gotime.domain.Departure
import com.julien_wff.gotime.ui.DeparturesScreen
import com.julien_wff.gotime.ui.DeparturesState
import com.julien_wff.gotime.ui.theme.GoTimeTheme
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.io.File
import android.graphics.Bitmap

@RunWith(AndroidJUnit4::class)
class DeparturesTest {
    @get:Rule val compose = createComposeRule()
    private val now = Instant.parse("2026-11-18T17:00:00Z")

    private fun visit(id: String = "a", status: String = "onTime", recorded: Instant = now,
        time: String = "2026-11-18T17:05:00Z", monitored: Boolean = true): JSONObject = JSONObject("""
        {"RecordedAtTime":"$recorded","MonitoredVehicleJourney":{
          "LineRef":{"value":"STIF:Line::C01739:"},"DestinationRef":{"value":"STIF:StopArea:SP:47898:"},
          "FramedVehicleJourneyRef":{"DatedVehicleJourneyRef":"$id"},"Monitored":$monitored,
          "JourneyNote":[{"value":"ERMU"}],"TrainNumbers":{"TrainNumberRef":[{"value":"131051"}]},
          "MonitoredCall":{"AimedDepartureTime":"2026-11-18T17:04:00Z","ExpectedDepartureTime":"$time",
          "DepartureStatus":"$status","DeparturePlatformName":{"value":"5"}}}}
        """)

    private fun payload(vararg visits: JSONObject): String = JSONObject().put("Siri", JSONObject().put("ServiceDelivery",
        JSONObject().put("StopMonitoringDelivery", JSONArray().put(JSONObject().put("Status", true)
            .put("ValidUntilTime", now.plusSeconds(180)).put("MonitoredStopVisit", JSONArray(visits.toList())))))).toString()

    @Test fun parserFiltersDirectionAndLineAndPastTrains() {
        val otherLine = visit("otherLine").also { it.getJSONObject("MonitoredVehicleJourney").put("LineRef", "wrong") }
        val otherDirection = visit("otherDirection").also { it.getJSONObject("MonitoredVehicleJourney").put("DestinationRef", "wrong") }
        val rows = PrimParser.parse(payload(visit(), otherLine, otherDirection,
            visit("past", time = "2026-11-18T16:59:00Z")), now)
        assertEquals(1, rows.size)
        assertEquals("5", rows.single().platform)
        assertEquals(60L, rows.single().delaySeconds)
        assertEquals("ERMU", rows.single().mission)
        assertTrue(rows.single().isFresh(now))
    }

    @Test fun newerDepartedUpdateRemovesOldPrediction() {
        assertTrue(PrimParser.parse(payload(visit(), visit(status = "departed", recorded = now.plusSeconds(1))), now).isEmpty())
    }

    @Test fun cancellationsUseScheduledTimeAndHaveNoDelay() {
        val row = PrimParser.parse(payload(visit(status = "cancelled")), now).single()
        assertTrue(row.cancelled)
        assertEquals(Instant.parse("2026-11-18T17:04:00Z"), row.time)
        assertNull(row.delaySeconds)
    }

    @Test fun unmonitoredTrainUsesSchedule() {
        val row = PrimParser.parse(payload(visit(monitored = false)), now).single()
        assertFalse(row.predicted)
        assertNull(row.delaySeconds)
        assertEquals(row.scheduled, row.time)
    }

    @Test fun missingExpectedTimeDoesNotInventDelay() {
        val item = visit().also { it.getJSONObject("MonitoredVehicleJourney").getJSONObject("MonitoredCall").remove("ExpectedDepartureTime") }
        val row = PrimParser.parse(payload(item), now).single()
        assertNull(row.delaySeconds)
        assertFalse(row.predicted)
    }

    @Test fun arrivalOnlyAndInvalidDepartureAreExcluded() {
        val item = visit().also {
            val call = it.getJSONObject("MonitoredVehicleJourney").getJSONObject("MonitoredCall")
            call.remove("AimedDepartureTime")
            call.put("ExpectedDepartureTime", "2026-11-18T18:00:00")
            call.put("ExpectedArrivalTime", "2026-11-18T17:05:00Z")
        }
        assertTrue(PrimParser.parse(payload(item), now).isEmpty())
    }

    @Test fun exactNormalizedDestinationFallbackAndFreshness() {
        val item = visit(recorded = now.minusSeconds(181)).also {
            it.getJSONObject("MonitoredVehicleJourney").put("DestinationRef", "unknown")
                .put("DestinationName", JSONArray().put(JSONObject().put("value", "Ermont - Eaubonne")))
        }
        val row = PrimParser.parse(payload(item), now).single()
        assertFalse(row.isFresh(now))
        assertFalse(row.copy(recorded = now.plusSeconds(61)).isFresh(now))
        assertFalse(row.copy(recorded = now, validUntil = now.minusSeconds(1)).isFresh(now))
        assertFalse(row.copy(recorded = null).isFresh(now))
    }

    @Test(expected = java.io.IOException::class) fun serviceFailureIsNotAnEmptyBoard() {
        PrimParser.parse("""{"Siri":{"ServiceDelivery":{"Status":false,"StopMonitoringDelivery":[]}}}""", now)
    }

    @Test fun boardShowsParisTimePlatformAndCancellation() {
        val rows = PrimParser.parse(payload(visit(), visit("cancel", "cancelled")), now)
        compose.setContent { GoTimeTheme { DeparturesScreen(DeparturesState(rows, updatedAt = now), now, {}) } }
        compose.onNodeWithText("Asnières-sur-Seine").assertIsDisplayed()
        compose.onNodeWithText("Ermont-Eaubonne").assertIsDisplayed()
        compose.onNodeWithText("18:05").assertIsDisplayed()
        compose.onNodeWithText("Dans 5 min").assertIsDisplayed()
        compose.onAllNodesWithText("Voie 5").assertCountEquals(2)
        compose.onNodeWithText("Supprimé").assertExists()
        compose.onNodeWithText("Autres départs").assertExists()
        compose.onNodeWithText("Les suivants").assertDoesNotExist()
    }

    @Test fun emptyStateDoesNotClaimNoService() {
        compose.setContent { GoTimeTheme { DeparturesScreen(DeparturesState(updatedAt = now), now, {}) } }
        compose.onNodeWithText("Aucun départ annoncé").assertIsDisplayed()
        compose.onNodeWithText("Cela ne signifie pas que la ligne est à l’arrêt.").assertIsDisplayed()
    }

    @Test fun errorKeepsLastDataWithWarningOutsideCard() {
        val rows = PrimParser.parse(payload(visit(), visit("following", time = "2026-11-18T17:10:00Z")), now)
        compose.setContent { GoTimeTheme { DeparturesScreen(DeparturesState(rows, updatedAt = now, error = "Connexion interrompue"), now, {}) } }
        compose.onNodeWithText("Horaires indisponibles").assertIsDisplayed()
        compose.onNodeWithText("Dernières données conservées ci-dessous.").assertIsDisplayed()
        compose.onNodeWithText("18:05").assertIsDisplayed()
        compose.onNodeWithText("Données à vérifier").assertDoesNotExist()
        compose.onNodeWithText("Dans 5 min").assertDoesNotExist()
        compose.onNodeWithText("Dans 10 min").assertDoesNotExist()
        compose.onNodeWithText("Horaire estimé").assertDoesNotExist()
        compose.onNodeWithText("+1 min · retard").assertDoesNotExist()
        compose.onNodeWithText("Prévu à 18:04").assertExists()
    }

    @Test fun staleDeparturesKeepTimesWithoutUncertaintyOrOnTimeLabels() {
        val rows = PrimParser.parse(payload(
            visit(recorded = now.minusSeconds(181)),
            visit("following", recorded = now.minusSeconds(181), time = "2026-11-18T17:10:00Z")
        ), now)
        compose.setContent { GoTimeTheme { DeparturesScreen(DeparturesState(rows, updatedAt = now), now, {}) } }
        compose.onNodeWithText("18:05").assertIsDisplayed()
        compose.onNodeWithText("18:10").assertIsDisplayed()
        compose.onNodeWithText("Données à vérifier").assertDoesNotExist()
        compose.onNodeWithText("A l'heure").assertDoesNotExist()
        compose.onNodeWithText("Prévu à 18:04").assertIsDisplayed()
        compose.onNodeWithText("Dans 5 min").assertDoesNotExist()
        compose.onNodeWithText("Dans 10 min").assertDoesNotExist()
        compose.onNodeWithText("Horaire estimé").assertDoesNotExist()
    }

    @Test fun countdownDisappearsWhenPredictionExpiresAndReturnsWithFreshData() {
        val currentTime = mutableStateOf(now)
        val rows = PrimParser.parse(payload(visit(), visit("following", time = "2026-11-18T17:10:00Z")), now)
        val state = mutableStateOf(DeparturesState(rows, updatedAt = now))
        compose.setContent { GoTimeTheme { DeparturesScreen(state.value, currentTime.value, {}) } }
        compose.onNodeWithText("Dans 5 min").assertExists()
        compose.onNodeWithText("Dans 10 min").assertExists()
        compose.runOnIdle { currentTime.value = now.plusSeconds(181) }
        compose.onAllNodes(hasText("Dans ", substring = true)).assertCountEquals(0)
        compose.onNodeWithText("Horaire estimé").assertDoesNotExist()
        compose.onNodeWithText("18:05").assertExists()
        compose.onNodeWithText("18:10").assertExists()
        compose.runOnIdle {
            state.value = DeparturesState(rows.map { it.copy(recorded = currentTime.value, validUntil = currentTime.value.plusSeconds(180)) },
                updatedAt = currentTime.value)
        }
        compose.onNodeWithText("Dans 2 min").assertExists()
        compose.onNodeWithText("Dans 7 min").assertExists()
    }

    @Test fun theoreticalAndStaleImminentTrainsDoNotShowLiveCountdowns() {
        val rows = PrimParser.parse(payload(
            visit(monitored = false),
            visit("stale", recorded = now.minusSeconds(181), time = "2026-11-18T17:00:30Z")
        ), now)
        compose.setContent { GoTimeTheme { DeparturesScreen(DeparturesState(rows, updatedAt = now), now, {}) } }
        compose.onNodeWithText("Départ imminent").assertDoesNotExist()
        compose.onAllNodes(hasText("Dans ", substring = true)).assertCountEquals(0)
        compose.onNodeWithText("Horaire théorique").assertExists()
        compose.onNodeWithText("18:00").assertExists()
        compose.onNodeWithText("18:04").assertExists()
    }

    @Test fun stationHeadingUsesTheThemeForegroundInLightAndDarkMode() {
        val dark = mutableStateOf(false)
        val state = DeparturesState(updatedAt = now)
        var foreground = 0
        compose.setContent {
            GoTimeTheme(darkTheme = dark.value) {
                foreground = MaterialTheme.colorScheme.onBackground.toArgb()
                DeparturesScreen(state, now, {})
            }
        }
        for (darkTheme in listOf(false, true)) {
            compose.runOnIdle { dark.value = darkTheme }
            val heading = compose.onNodeWithText(state.journey.stop.stationName).captureToImage().asAndroidBitmap()
            val pixels = IntArray(heading.width * heading.height)
            heading.getPixels(pixels, 0, heading.width, 0, 0, heading.width, heading.height)
            assertTrue("Heading foreground in dark mode = $darkTheme", foreground in pixels)
        }
    }

    @Test fun pullDownRefreshesWith59SecondsRemaining() {
        val currentTime = mutableStateOf(now)
        var pulls = 0
        val state = DeparturesState(updatedAt = now, nextRefreshAt = now.plusSeconds(60))
        compose.setContent { GoTimeTheme { DeparturesScreen(state, currentTime.value, { pulls++ }) } }
        compose.onNodeWithText("Actualisation dans 60 s").assertIsDisplayed()
        compose.onNodeWithText("Actualiser").assertDoesNotExist()
        compose.runOnIdle { currentTime.value = now.plusSeconds(1) }
        compose.onNodeWithText("Actualisation dans 59 s").assertIsDisplayed()
        compose.onRoot().performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(1, pulls); currentTime.value = now.plusSeconds(60) }
        compose.onNodeWithText("Actualisation automatique").assertIsDisplayed()
        compose.onNodeWithText("Actualiser").assertDoesNotExist()
    }

    @Test fun boardOmitsCityAndAttributionAndRefreshWhileLoading() {
        val journey = com.julien_wff.gotime.domain.Journey.Default.let {
            it.copy(stop = it.stop.copy(name = "Asnières-sur-Seine (Asnières-sur-Seine)"))
        }
        compose.setContent { GoTimeTheme {
            DeparturesScreen(DeparturesState(journey = journey, refreshing = true), now, {})
        } }
        compose.onNodeWithText("Asnières-sur-Seine").assertIsDisplayed()
        compose.onNodeWithText(journey.stop.name).assertDoesNotExist()
        compose.onNodeWithText("Actualiser").assertDoesNotExist()
        compose.onNodeWithText("Horaires Île-de-France Mobilités · Heure de Paris").assertDoesNotExist()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.getExternalFilesDir(null), "board-simplified.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun nextTrainOnlyShowsDistinctUsefulDetailsAcrossStates() {
        val train = Departure("hero", now.plusSeconds(420), now.plusSeconds(420), now,
            now.plusSeconds(180), "131051", "ERMU", "5", "onTime", true, 0, false)
        val current = mutableStateOf(train)
        compose.setContent { GoTimeTheme {
            DeparturesScreen(DeparturesState(listOf(current.value), updatedAt = now), now, {})
        } }
        fun capture(name: String) {
            compose.waitForIdle()
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        capture("card-polish-on-time")
        compose.onAllNodesWithText("18:07").assertCountEquals(1)
        compose.onNodeWithText("Dans 7 min").assertIsDisplayed()
        compose.onNodeWithText("À l’heure").assertIsDisplayed()
        compose.onNodeWithText("Prévu à 18:07").assertDoesNotExist()
        compose.onNodeWithText("Horaire estimé").assertDoesNotExist()
        compose.onNodeWithText("Train 131051").assertDoesNotExist()

        compose.runOnIdle { current.value = train.copy(recorded = now.minusSeconds(181)) }
        compose.onNodeWithText("Dans 7 min").assertDoesNotExist()
        compose.onNodeWithText("À l’heure").assertDoesNotExist()
        compose.onNodeWithText("Prévu à 18:07").assertDoesNotExist()
        compose.onNodeWithText("Voie 5").assertIsDisplayed()
        capture("card-polish-stale")

        compose.runOnIdle { current.value = train.copy(scheduled = null, delaySeconds = null, mission = "", platform = "") }
        compose.onNodeWithText("Horaire communiqué").assertDoesNotExist()
        compose.onNodeWithText("Retard non communiqué").assertDoesNotExist()
        compose.onNodeWithText("Ligne J").assertDoesNotExist()
        compose.onNodeWithText("Voie non annoncée").assertIsDisplayed()
        capture("card-polish-missing")

        compose.runOnIdle { current.value = train.copy(scheduled = now.plusSeconds(300), delaySeconds = 120) }
        compose.onNodeWithText("+2 min · retard").assertIsDisplayed()
        compose.onAllNodesWithText("Prévu à 18:05").assertCountEquals(1)
        capture("card-polish-delayed")

        compose.runOnIdle { current.value = train.copy(atPlatform = true) }
        compose.onNodeWithText("À quai").assertIsDisplayed()
        compose.onNodeWithText("À l’heure").assertDoesNotExist()

        compose.runOnIdle { current.value = train.copy(predicted = false, delaySeconds = null) }
        compose.onNodeWithText("Dans 7 min").assertDoesNotExist()
        compose.onNodeWithText("Prévu à 18:07").assertDoesNotExist()
        compose.onNodeWithText("Suivi non disponible").assertDoesNotExist()
        compose.onAllNodesWithText("18:07").assertCountEquals(1)
    }
}
