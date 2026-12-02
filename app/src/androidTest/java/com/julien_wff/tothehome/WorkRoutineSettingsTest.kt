package com.julien_wff.tothehome

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.domain.*
import com.julien_wff.tothehome.notifications.WorkRoutineState
import com.julien_wff.tothehome.ui.*
import com.julien_wff.tothehome.ui.theme.ToTheHomeTheme
import com.julien_wff.tothehome.data.WorkRoutinePreferences
import com.julien_wff.tothehome.data.journeyDataStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import java.io.File
import java.time.Instant
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkRoutineSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun activeSessionRemainsReadableAndCanBeStopped() {
        val dark = mutableStateOf(false)
        val session = mutableStateOf(WorkSession(WorkLocation(48.9, 2.3), 10,
            WorkPhase.AtWork, bootCount = 0))
        var stops = 0
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (dark.value) 1.3f else 1f)) {
                ToTheHomeTheme(dark.value) { Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.width(360.dp).padding(24.dp)) {
                        SettingsHeading("Notifications")
                        Spacer(Modifier.height(8.dp))
                        ActiveRoutineSession(session.value) { stops++ }
                    }
                } }
            }
        }
        compose.onNodeWithText("Au travail").assertIsDisplayed()
        capture("session-panel-light")
        compose.onNodeWithText("Arr\u00eater le suivi").performClick()
        compose.runOnIdle { assertEquals(1, stops); dark.value = true }
        capture("session-panel-dark-large")
        compose.runOnIdle { session.value = session.value.copy(phase = WorkPhase.Checking) }
        compose.onNodeWithText("V\u00e9rification de votre pr\u00e9sence\u2026").assertIsDisplayed()
        capture("session-panel-checking-dark-large")
        compose.runOnIdle { session.value = session.value.copy(phase = WorkPhase.Walking,
            exitAt = Instant.parse("2026-11-23T17:00:00Z"),
            deadline = Instant.parse("2026-11-23T17:10:00Z")) }
        compose.onNodeWithText("Arr\u00eat pr\u00e9vu \u00e0 18:10").assertIsDisplayed()
        capture("session-panel-walking-dark-large")
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "routine-captures").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun settingsHubShowsTheJourneyRoutineAndNotificationsAtLargeText() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as FixtureApplication
        val preferences = WorkRoutinePreferences(context.journeyDataStore)
        val original = preferences.records.first()
        val dark = mutableStateOf(false)
        try {
            preferences.update { RoutineRecord(WorkRoutine(enabled = true, location = WorkLocation(48.9, 2.3))) }
            compose.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, if (dark.value) 1.3f else 1f)) {
                    ToTheHomeTheme(dark.value) { SettingsHome(Journey.Default, {}, {}, app.routine, app.notifications, {}) }
                }
            }
            compose.waitUntil(5000) { app.routine.state.value.ready && app.notifications.state.value.ready }
            compose.onNodeWithContentDescription("Modifier le trajet").assertExists()
            compose.onNodeWithText("Départ automatique").assertIsDisplayed()
            capture("settings-hub-light")
            compose.runOnIdle { dark.value = true }
            capture("settings-hub-dark-large")
            compose.onNodeWithText("Notifications").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Suivre les prochains départs").performScrollTo().assertIsDisplayed()
            capture("settings-hub-dark-large-footer")
        } finally { preferences.update { original } }
    }

    @Test fun routineControlsAreIndependentAndMissingAccessExplainsHowToFinish() {
        val state = mutableStateOf(WorkRoutineState(ready = true))
        var selected = ""
        compose.setContent {
            ToTheHomeTheme { Surface {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
                    WorkRoutineSettingsContent(state.value, {
                        state.value = state.value.copy(record = state.value.record.copy(routine =
                            state.value.record.routine.copy(enabled = it)), issue = "Choisir votre lieu de travail")
                    }, { selected = "location" }, { selected = "time" }, { selected = "duration" }, { selected = "access" })
                }
            } }
        }
        compose.onNodeWithText("Du lundi au vendredi").performClick()
        compose.onNodeWithText("Lieu de travail manquant").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Choisir le lieu de travail").performClick()
        compose.runOnIdle { assertTrue(state.value.record.routine.enabled); assertEquals("access", selected) }
        compose.onNodeWithText("Lieu de travail").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("location", selected) }
        compose.onNodeWithText("Heure de vérification").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("time", selected) }
        compose.onNodeWithText("Temps jusqu'à la gare").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("duration", selected) }
    }

    @Test fun durationRejectsInvalidMinutesAndKeepsTheDraftAcrossRecreation() {
        var saved: Int? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent { ToTheHomeTheme { RoutineDurationDialog(10, {}, { saved = it }) } }
        compose.onNodeWithText("Minutes").performTextReplacement("0")
        compose.onNodeWithText("Valider").assertIsNotEnabled()
        compose.onNodeWithText("Minutes").performTextReplacement("121")
        compose.onNodeWithText("Valider").assertIsNotEnabled()
        compose.onNodeWithText("Minutes").performTextReplacement("18")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Minutes").assertTextContains("18")
        compose.onNodeWithText("Valider").performClick()
        compose.runOnIdle { assertEquals(18, saved) }
    }

    @Test fun routineStatesRemainReadableInBothThemesAndCaptureForReview() {
        val dark = mutableStateOf(false)
        val state = mutableStateOf(WorkRoutineState(ready = true, record = RoutineRecord(
            WorkRoutine(enabled = true, location = WorkLocation(48.9, 2.3))),
            nextCheck = Instant.parse("2026-11-23T16:00:00Z")))
        compose.setContent { ToTheHomeTheme(dark.value) { Surface {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
                WorkRoutineSettingsContent(state.value, {}, {}, {}, {}, {}, "12 rue de la Paix, Paris")
            }
        } } }
        compose.onNodeWithText("12 rue de la Paix, Paris\nRayon de 150 m").assertExists()
        compose.onNodeWithText("Prochaine vérification", substring = true).assertExists()
        compose.onNodeWithText("Le suivi reste visible", substring = true).assertDoesNotExist()
        capture("routine-light")
        compose.runOnIdle { dark.value = true }
        capture("routine-dark")
        compose.runOnIdle {
            val now = Instant.parse("2026-11-21T16:00:00Z")
            state.value = state.value.copy(record = state.value.record.copy(session = WorkSession(
                WorkLocation(48.9, 2.3), 10, WorkPhase.Walking, now, now.plusSeconds(600), 600_000, 0)))
        }
        compose.onNodeWithText("Prochaine vérification", substring = true).performScrollTo().assertIsDisplayed()
        capture("routine-walking-dark")
    }

    @Test fun manualStartShowsProgressAndPreventsStartingAnActiveSession() {
        val state = mutableStateOf(WorkRoutineState(ready = true,
            record = RoutineRecord(WorkRoutine(true, WorkLocation(48.9, 2.3)))))
        val dark = mutableStateOf(false)
        val manualMonitoring = mutableStateOf(false)
        var starts = 0
        val failures = mutableListOf<String>()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (dark.value) 1.3f else 1f)) {
                ToTheHomeTheme(dark.value) { Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
                        WorkRoutineSettingsContent(state.value, {}, {}, {}, {}, {}, "12 rue de la Paix, Paris",
                            onStartNow = { starts++; state.value = state.value.copy(starting = true, error = null,
                                record = state.value.record.copy(outcome = null)) },
                            manualMonitoring = manualMonitoring.value, onStartFailure = failures::add)
                    }
                } }
            }
        }
        compose.onNodeWithText("Démarrer maintenant").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Votre présence dans la zone", substring = true).assertDoesNotExist()
        capture("manual-start-light")
        compose.onNodeWithText("Démarrer maintenant").performClick()
        compose.onNodeWithText("Vérification de votre présence…").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, starts); dark.value = true }
        capture("manual-start-checking-dark-large")
        compose.runOnIdle {
            state.value = state.value.copy(starting = false, record = state.value.record.copy(session =
                WorkSession(WorkLocation(48.9, 2.3), 10, WorkPhase.AtWork, bootCount = 0)))
        }
        compose.onNodeWithText("Suivi en cours").performScrollTo().assertIsNotEnabled()
        capture("manual-start-active-dark-large")
        compose.runOnIdle {
            state.value = state.value.copy(record = state.value.record.copy(session = null,
                outcome = "Absent du travail lors de la vérification."))
        }
        compose.onNodeWithText("Démarrer maintenant").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Absent du travail lors de la vérification.").assertDoesNotExist()
        compose.runOnIdle { assertTrue(failures.isEmpty()) }
        compose.onNodeWithText("Démarrer maintenant").performClick()
        compose.runOnIdle { state.value = state.value.copy(starting = false,
            record = state.value.record.copy(outcome = "Absent du travail lors de la vérification.")) }
        compose.runOnIdle { assertEquals(listOf("Absent du travail lors de la vérification."), failures) }
        capture("manual-start-outside-dark-large")
        compose.runOnIdle { manualMonitoring.value = true }
        compose.onNodeWithText("Suivi en cours").performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, failures.size); manualMonitoring.value = false }
        compose.onNodeWithText("Démarrer maintenant").performClick()
        compose.runOnIdle { state.value = state.value.copy(starting = false, error = "Suivi non démarré. Réessayez.") }
        compose.runOnIdle { assertEquals(listOf("Absent du travail lors de la vérification.", "Suivi non démarré. Réessayez."), failures) }
        compose.runOnIdle { state.value = state.value.copy(issue = "Activer la localisation") }
        compose.onNodeWithText("Démarrer maintenant").performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { state.value = state.value.copy(record = state.value.record.copy(routine =
            state.value.record.routine.copy(enabled = false))) }
        compose.onNodeWithText("Démarrer maintenant").assertDoesNotExist()
    }

    @Test fun radiusPickerOffersOnlyTheRequestedSizes() {
        val radius = mutableStateOf(150)
        compose.setContent { ToTheHomeTheme { Surface {
            Column(Modifier.padding(24.dp)) { WorkRadiusPicker(radius.value) { radius.value = it } }
        } } }
        for ((index, option) in listOf(25, 50, 75, 100, 150, 200, 500).withIndex()) {
            compose.onNodeWithContentDescription("Rayon de la zone de travail")
                .performSemanticsAction(SemanticsActions.SetProgress) { it(index.toFloat()) }
            compose.runOnIdle { assertEquals(option, radius.value) }
            compose.onNodeWithText("$option m").assertIsDisplayed()
        }
        capture("radius-slider")
    }

    @Test fun missingBackgroundLocationHasAnIntegratedExplicitAction() {
        var opened = false
        compose.setContent { ToTheHomeTheme { Surface {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
                WorkRoutineSettingsContent(WorkRoutineState(ready = true,
                    record = RoutineRecord(WorkRoutine(true, WorkLocation(48.9, 2.3))),
                    issue = "Autoriser la position en permanence"), {}, {}, {}, {}, { opened = true },
                    "12 rue de la Paix, Paris")
            }
        } } }
        compose.onNodeWithText("Localisation en arrière-plan").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Autoriser en permanence").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(opened) }
        capture("settings-missing-background")
    }
}
