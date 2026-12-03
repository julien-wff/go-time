package com.julien_wff.tothehome

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.domain.*
import com.julien_wff.tothehome.notifications.DepartureNotifications
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import java.time.DayOfWeek

class TripsUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun boardSwitchesTripAndEditorShowsItsOwnSchedule() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as FixtureApplication
        val before = runBlocking { app.trips.library.first() }
        val original = checkNotNull(before.lastViewed)
        val route = original.journey.copy(stop = original.journey.stop.copy(name = "Gare samedi (Paris)",
            monitoringRef = "fixture:saturday"))
        val trip = SavedTrip("ui-test-saturday", route, "Samedi matin",
            WorkRoutine(enabled = true, location = WorkLocation(48.9, 2.3), days = setOf(DayOfWeek.SATURDAY)))
        try {
            runBlocking { app.trips.save(trip, adding = true); app.trips.select(original.id) }
            instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
            compose.waitUntil(20_000) { app.notifications.state.value.ready && !app.notifications.state.value.saving }
            compose.runOnIdle { app.notifications.setEnabled(true, original.id) }
            val manager = app.getSystemService(NotificationManager::class.java)
            fun posted() = manager.activeNotifications.singleOrNull { it.id == DepartureNotifications.NOTIFICATION_ID }?.notification
            fun trackedRoute() = posted()?.extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            val originalStation = original.journey.stop.name.replace(Regex(" \\([^()]*\\)$"), "")
            val originalRoute = "$originalStation → ${original.journey.direction.name}"
            compose.waitUntil(20_000) { trackedRoute()?.contains(originalRoute) == true }
            compose.onNodeWithText(originalStation).performClick()
            compose.onNodeWithText(trip.name).performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithText("Gare samedi").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Gare samedi").assertIsDisplayed()
            org.junit.Assert.assertTrue(trackedRoute()?.contains(originalRoute) == true)
            compose.onNodeWithText("Gare samedi").performClick()
            compose.onNodeWithText("Gérer les trajets").performClick()
            compose.onNodeWithText("Gare samedi → ${trip.journey.direction.name}").assertExists()
            compose.onNodeWithText(trip.name).performClick()
            compose.onNodeWithContentDescription("samedi").assertIsSelected()
            compose.onNodeWithContentDescription("lundi").assertIsNotSelected()
            val monday = compose.onNodeWithContentDescription("lundi").fetchSemanticsNode().boundsInRoot
            val sunday = compose.onNodeWithContentDescription("dimanche").fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertEquals(monday.top, sunday.top, 1f)
            org.junit.Assert.assertEquals(monday.width, sunday.width, 1f)
        } finally {
            compose.runOnIdle { app.notifications.stop() }
            runBlocking { app.trips.delete(trip.id); app.trips.select(original.id) }
        }
    }
}
