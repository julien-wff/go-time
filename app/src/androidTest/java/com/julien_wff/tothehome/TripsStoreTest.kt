package com.julien_wff.tothehome

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.data.*
import com.julien_wff.tothehome.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

class TripsStoreTest {
    @Test fun upgradeKeepsRouteScheduleAndActiveSessionAndDoesNotResurrectDeletedTrips() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("legacy-trips", ".preferences_pb", context.cacheDir)
        file.delete()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) { file }
            val original = Journey.Default.copy(stop = Journey.Default.stop.copy(name = "Départ enregistré"))
            JourneyPreferences(store).save(original)
            val location = WorkLocation(48.9, 2.3)
            val handled = LocalDate.of(2026, 11, 27)
            val session = WorkSession(location, 12, WorkPhase.AtWork, bootCount = 1)
            WorkRoutinePreferences(store).update {
                RoutineRecord(WorkRoutine(true, location, LocalTime.of(18, 30), 12), session, handled)
            }
            val trips = TripsStore(store)
            val migrated = trips.library.first()
            val legacy = migrated.trips.single()
            assertEquals(original, legacy.journey)
            assertEquals(Weekdays, legacy.routine.days)
            assertEquals(handled, legacy.handledDate)
            assertEquals(session.copy(tripId = legacy.id), migrated.session)

            val saturday = SavedTrip("weekend", Journey.Default, "Samedi",
                WorkRoutine(true, location, LocalTime.of(9, 0), days = setOf(DayOfWeek.SATURDAY)))
            trips.save(saturday, adding = true)
            assertEquals(saturday, trips.library.first().lastViewed)
            assertEquals(legacy.id, trips.library.first().session?.tripId)
            trips.delete(legacy.id)
            assertNull(trips.library.first().session)
            NotificationPreferencesStore(store).setTrackedTrip(1, saturday.id)
            assertEquals(saturday.id, NotificationPreferencesStore(store).preferences.first().tripId)
            trips.delete(saturday.id)
            assertNull(NotificationPreferencesStore(store).preferences.first().enabledBootCount)
            assertTrue(TripsStore(store).library.first().trips.isEmpty())
        } finally {
            scope.cancel()
            scope.coroutineContext.job.join()
            file.delete()
        }
    }
}
