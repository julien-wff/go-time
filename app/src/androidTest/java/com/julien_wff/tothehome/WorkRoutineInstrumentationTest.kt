package com.julien_wff.tothehome

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.data.*
import com.julien_wff.tothehome.domain.*
import com.julien_wff.tothehome.notifications.*
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.util.UUID
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkRoutineInstrumentationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val app get() = context.applicationContext as FixtureApplication
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val work = WorkLocation(48.9, 2.3)

    private suspend fun waitFor(condition: () -> Boolean) = withTimeout(30_000) {
        while (!condition()) delay(100)
    }

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
        }
    }

    private fun access() {
        for (permission in listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION))
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, permission)
        shell("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
        shell("appops set --uid ${context.packageName} SCHEDULE_EXACT_ALARM allow")
        shell("appops set ${context.packageName} android:mock_location allow")
    }

    @Suppress("DEPRECATION")
    private fun mockProvider(): LocationManager = context.getSystemService(LocationManager::class.java).apply {
        addTestProvider(LocationManager.FUSED_PROVIDER, false, false, false, false, true, true, true,
            Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
        setTestProviderEnabled(LocationManager.FUSED_PROVIDER, true)
    }

    private fun LocationManager.fix(latitude: Double) {
        setTestProviderLocation(LocationManager.FUSED_PROVIDER, Location(LocationManager.FUSED_PROVIDER).apply {
            this.latitude = latitude; longitude = work.longitude; accuracy = 5f
            time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        })
    }

    @Test fun stopWinsOverAnInFlightSessionWrite() = runBlocking {
        access()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val session = WorkSession(work, 10, WorkPhase.AtWork, bootCount = app.routine.bootCount)
        val records = MutableStateFlow(RoutineRecord(WorkRoutine(true, work), session))
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val repository = object : WorkRoutineRepository {
            override val records = records
            override suspend fun update(transform: (RoutineRecord) -> RoutineRecord) {
                val next = transform(records.value)
                if (next.session?.phase == WorkPhase.Walking) { entered.complete(Unit); release.await() }
                records.value = next
            }
        }
        val notificationPreferences = object : NotificationPreferencesRepository {
            override val preferences = MutableStateFlow(NotificationPreferences())
            override suspend fun setLeaveByCountdownEnabled(enabled: Boolean) {
                preferences.value = preferences.value.copy(leaveByCountdownEnabled = enabled)
            }
            override suspend fun setEnabledBootCount(bootCount: Int?) { preferences.value = preferences.value.copy(enabledBootCount = bootCount) }
        }
        val controller = withContext(Dispatchers.Main) {
            WorkRoutineController(context, repository, NotificationController(context, notificationPreferences, scope), scope)
        }
        try {
            waitFor { controller.state.value.ready }
            val now = Instant.now()
            val pending = scope.async { controller.changeSession(session.copy(phase = WorkPhase.Walking,
                exitAt = now, deadline = now.plusSeconds(600), deadlineElapsed = SystemClock.elapsedRealtime() + 600_000)) }
            withTimeout(5000) { entered.await() }
            instrumentation.runOnMainSync { controller.clearSession() }
            release.complete(Unit)
            assertFalse(pending.await())
            waitFor { records.value.session == null }
            assertNull(controller.state.value.record.session)
        } finally {
            release.complete(Unit)
            scope.cancel(); scope.coroutineContext.job.join()
            instrumentation.runOnMainSync { app.routine.reconcile() }
        }
    }

    @Test fun expiredGoogleCoordinatesArePurgedWhileTheirReferenceAndRadiusSurvive() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val expired = work.copy(placeId = "saved-place", radiusMeters = 250, fetchedAt = Instant.now().minusSeconds(31 * 86400L))
        val records = MutableStateFlow(RoutineRecord(WorkRoutine(location = expired)))
        val repository = object : WorkRoutineRepository {
            override val records = records
            override suspend fun update(transform: (RoutineRecord) -> RoutineRecord) { records.value = transform(records.value) }
        }
        val controller = withContext(Dispatchers.Main) { WorkRoutineController(context, repository, app.notifications, scope) }
        try {
            waitFor { controller.state.value.ready }
            assertNull(records.value.routine.location)
            assertEquals("saved-place", records.value.routine.placeId)
            assertEquals(250, records.value.routine.radiusMeters)
            assertFalse(records.value.routine.enabled)
        } finally { scope.cancel(); scope.coroutineContext.job.join() }
    }

    @Test fun duplicateCheckpointsClaimTheWeekdayOnlyOnce() = runBlocking {
        access()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val records = MutableStateFlow(RoutineRecord(WorkRoutine(true, work)))
        val repository = object : WorkRoutineRepository {
            override val records = records
            override suspend fun update(transform: (RoutineRecord) -> RoutineRecord) {
                val next = transform(records.value)
                delay(10)
                records.value = next
            }
        }
        val notificationPreferences = object : NotificationPreferencesRepository {
            override val preferences = MutableStateFlow(NotificationPreferences())
            override suspend fun setLeaveByCountdownEnabled(enabled: Boolean) {
                preferences.value = preferences.value.copy(leaveByCountdownEnabled = enabled)
            }
            override suspend fun setEnabledBootCount(bootCount: Int?) { preferences.value = preferences.value.copy(enabledBootCount = bootCount) }
        }
        val controller = withContext(Dispatchers.Main) {
            WorkRoutineController(context, repository, NotificationController(context, notificationPreferences, scope), scope)
        }
        try {
            waitFor { controller.state.value.ready }
            val monday = Instant.parse("2026-11-23T16:00:00Z")
            val attempts = List(2) { scope.async { controller.checkpoint(monday) } }.awaitAll()
            assertEquals(1, attempts.count { it != null })
            assertEquals(monday.atZone(WorkZone).toLocalDate(), records.value.handledDate)
        } finally {
            scope.cancel(); scope.coroutineContext.job.join()
            instrumentation.runOnMainSync { app.routine.reconcile() }
        }
    }

    @Test fun manualCheckpointBypassesTheScheduleButRejectsActiveAndDisabledRoutines() = runBlocking {
        access()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val saturday = Instant.parse("2026-11-21T08:00:00Z")
        val today = saturday.atZone(WorkZone).toLocalDate()
        val records = MutableStateFlow(RoutineRecord(WorkRoutine(true, work), handledDate = today))
        val repository = object : WorkRoutineRepository {
            override val records = records
            override suspend fun update(transform: (RoutineRecord) -> RoutineRecord) { records.value = transform(records.value) }
        }
        val notificationPreferences = object : NotificationPreferencesRepository {
            override val preferences = MutableStateFlow(NotificationPreferences())
            override suspend fun setLeaveByCountdownEnabled(enabled: Boolean) {
                preferences.value = preferences.value.copy(leaveByCountdownEnabled = enabled)
            }
            override suspend fun setEnabledBootCount(bootCount: Int?) { preferences.value = preferences.value.copy(enabledBootCount = bootCount) }
        }
        val controller = withContext(Dispatchers.Main) {
            WorkRoutineController(context, repository, NotificationController(context, notificationPreferences, scope), scope)
        }
        try {
            waitFor { controller.state.value.ready }
            assertNull(controller.checkpoint(saturday))
            val session = controller.checkpoint(saturday, manual = true)
            assertNotNull(session)
            assertEquals(WorkPhase.Checking, session!!.phase)
            assertEquals(today, records.value.handledDate)
            assertNull(controller.checkpoint(saturday, manual = true))
            records.value = records.value.copy(session = null, routine = records.value.routine.copy(enabled = false))
            assertNull(controller.checkpoint(saturday, manual = true))
        } finally {
            scope.cancel(); scope.coroutineContext.job.join()
            instrumentation.runOnMainSync { app.routine.reconcile() }
        }
    }

    @Test fun manualStartChecksTheZoneAndCanRetryAfterAnOutsideCheck() = runBlocking {
        access()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val preferences = WorkRoutinePreferences(context.journeyDataStore)
        val original = preferences.records.first()
        val notificationPreferences = NotificationPreferencesStore(context.journeyDataStore)
        val originalLeaveBy = notificationPreferences.preferences.first().leaveByCountdownEnabled
        fun postedMatches(travelMinutes: Int?): Boolean {
            val content = DepartureNotificationContent.from(app.departures.state.value, Instant.now(), travelMinutes)
            val posted = manager.activeNotifications.singleOrNull {
                it.id == DepartureNotifications.NOTIFICATION_ID
            }?.notification ?: return false
            return content.countdownAt != null && posted.`when` == content.countdownAt.toEpochMilli()
        }
        waitFor { app.routine.state.value.ready && app.notifications.state.value.ready }
        instrumentation.runOnMainSync { app.notifications.stop() }
        waitFor { !app.notifications.state.value.saving && app.routine.state.value.record.session == null }
        val locations = mockProvider()
        try {
            notificationPreferences.setLeaveByCountdownEnabled(true)
            val today = Instant.now().atZone(WorkZone).toLocalDate()
            preferences.update { RoutineRecord(WorkRoutine(true, work, checkTime = LocalTime.MAX), handledDate = today) }
            waitFor { app.routine.state.value.record.routine.checkTime == LocalTime.MAX }
            locations.fix(work.latitude + 0.02)
            instrumentation.runOnMainSync { app.routine.startNow(); app.routine.startNow() }
            waitFor { app.routine.state.value.record.outcome?.contains("Absent") == true }
            waitFor { app.routine.state.value.record.session == null && !app.notifications.state.value.saving }
            assertTrue(manager.activeNotifications.none { it.id == DepartureNotifications.NOTIFICATION_ID })
            locations.fix(work.latitude)
            instrumentation.runOnMainSync { app.routine.startNow() }
            waitFor { app.routine.state.value.record.session?.phase == WorkPhase.AtWork }
            waitFor { postedMatches(10) }
            val sessionId = app.routine.state.value.record.session!!.id
            instrumentation.runOnMainSync { app.routine.startNow() }
            assertEquals(sessionId, app.routine.state.value.record.session!!.id)
            assertFalse(app.notifications.state.value.enabled)
            assertEquals(LocalTime.MAX, app.routine.state.value.record.routine.checkTime)
            instrumentation.runOnMainSync { app.notifications.stop() }
            waitFor { !app.notifications.state.value.saving && app.routine.state.value.record.session == null }
            instrumentation.runOnMainSync { app.notifications.setEnabled(true) }
            waitFor { app.notifications.state.value.enabled && postedMatches(null) }
            assertTrue(app.notifications.state.value.leaveByCountdownEnabled)

        } finally {
            instrumentation.runOnMainSync { app.notifications.stop() }
            waitFor { !app.notifications.state.value.saving && app.routine.state.value.record.session == null }
            preferences.update { original.copy(session = null) }
            notificationPreferences.setLeaveByCountdownEnabled(originalLeaveBy)
            locations.removeTestProvider(LocationManager.FUSED_PROVIDER)
            shell("appops set ${context.packageName} android:mock_location default")
            scenario.close()
        }
    }

    @Suppress("DEPRECATION")
    @Test fun manualStartWaitsForAnAccurateNetworkFixWhenFusedStaysCoarse() = runBlocking {
        access()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val preferences = WorkRoutinePreferences(context.journeyDataStore)
        val original = preferences.records.first()
        waitFor { app.routine.state.value.ready && app.notifications.state.value.ready }
        instrumentation.runOnMainSync { app.notifications.stop() }
        waitFor { !app.notifications.state.value.saving && app.routine.state.value.record.session == null }
        val locations = mockProvider()
        locations.addTestProvider(LocationManager.NETWORK_PROVIDER, false, false, false, false, true, true, true,
            Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
        locations.setTestProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        val fixes = launch {
            while (isActive) {
                for ((provider, accuracy) in listOf(LocationManager.FUSED_PROVIDER to 100f, LocationManager.NETWORK_PROVIDER to 10f)) {
                    locations.setTestProviderLocation(provider, Location(provider).apply {
                        latitude = work.latitude; longitude = work.longitude; this.accuracy = accuracy
                        time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                    })
                }
                delay(200)
            }
        }
        try {
            preferences.update { RoutineRecord(WorkRoutine(true, work.copy(radiusMeters = 50), checkTime = LocalTime.MAX)) }
            waitFor { app.routine.state.value.record.routine.location?.radiusMeters == 50 }
            delay(250)
            instrumentation.runOnMainSync { app.routine.startNow() }
            withTimeout(5000) {
                waitFor { app.routine.state.value.record.session?.phase == WorkPhase.AtWork ||
                    app.routine.state.value.record.outcome?.startsWith("Position non confirmée") == true }
            }
            assertEquals("A coarse fused fix must not end verification before a precise network fix arrives",
                WorkPhase.AtWork, app.routine.state.value.record.session?.phase)
        } finally {
            fixes.cancelAndJoin()
            instrumentation.runOnMainSync { app.notifications.stop() }
            waitFor { !app.notifications.state.value.saving && app.routine.state.value.record.session == null }
            preferences.update { original.copy(session = null) }
            locations.removeTestProvider(LocationManager.FUSED_PROVIDER)
            locations.removeTestProvider(LocationManager.NETWORK_PROVIDER)
            shell("appops set ${context.packageName} android:mock_location default")
            scenario.close()
        }
    }

    @Test fun routineAndActiveDeadlineSurviveReopeningWithoutLosingTheJourney() = runBlocking {
        val file = File(context.cacheDir, "routine-${UUID.randomUUID()}.preferences_pb")
        var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val now = Instant.now()
        val saved = RoutineRecord(WorkRoutine(true, work, LocalTime.of(16, 45), 12),
            WorkSession(work, 12, WorkPhase.Walking, now, now.plusSeconds(720), 800_000, 4),
            now.atZone(WorkZone).toLocalDate(), "Au travail")
        try {
            var store = PreferenceDataStoreFactory.create(scope = scope) { file }
            JourneyPreferences(store).save(Journey.Default)
            WorkRoutinePreferences(store).update { saved }
            scope.cancel(); scope.coroutineContext.job.join()
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            store = PreferenceDataStoreFactory.create(scope = scope) { file }
            assertEquals(saved, WorkRoutinePreferences(store).records.first())
            assertEquals(Journey.Default, JourneyPreferences(store).journey.first())
            try { WorkRoutineJson.decode("{}"); fail("Invalid routine must not silently reset") }
            catch (_: java.io.IOException) { }
        } finally { scope.cancel(); scope.coroutineContext.job.join(); file.delete() }
    }

    @Test fun automaticSessionConfirmsExitCancelsOnReturnAndExpiresWithoutDisablingTheRoutine() = runBlocking {
        access()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val preferences = WorkRoutinePreferences(context.journeyDataStore)
        val original = preferences.records.first()
        val notificationPreferences = NotificationPreferencesStore(context.journeyDataStore)
        val originalLeaveBy = notificationPreferences.preferences.first().leaveByCountdownEnabled
        fun postedOffset(minutes: Int): Boolean {
            val departure = app.departures.state.value.departures.firstOrNull() ?: return false
            val posted = manager.activeNotifications.singleOrNull {
                it.id == DepartureNotifications.NOTIFICATION_ID
            }?.notification ?: return false
            return posted.`when` == departure.time.minusSeconds(minutes * 60L).toEpochMilli()
        }
        waitFor { app.routine.state.value.ready && app.notifications.state.value.ready }
        instrumentation.runOnMainSync { app.notifications.stop() }
        waitFor { !app.notifications.state.value.saving && app.routine.state.value.record.session == null }
        val locations = mockProvider()
        try {
            notificationPreferences.setLeaveByCountdownEnabled(true)
            locations.fix(work.latitude)
            val session = WorkSession(work, 1, bootCount = app.routine.bootCount)
            preferences.update { RoutineRecord(WorkRoutine(true, work, travelMinutes = 1), session) }
            waitFor { app.routine.state.value.record.session?.id == session.id }
            instrumentation.runOnMainSync { app.routine.startService(WorkRoutineController.RESTORE) }
            waitFor { app.routine.state.value.record.session?.phase == WorkPhase.AtWork }
            waitFor { manager.activeNotifications.any { it.id == DepartureNotifications.NOTIFICATION_ID &&
                it.notification.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING) } }
            assertFalse(app.notifications.state.value.enabled)
            waitFor { postedOffset(3) }
            instrumentation.runOnMainSync { app.notifications.setLeaveByCountdownEnabled(false) }
            waitFor { !app.notifications.state.value.saving && postedOffset(0) }
            instrumentation.runOnMainSync { app.notifications.setLeaveByCountdownEnabled(true) }
            waitFor { !app.notifications.state.value.saving && postedOffset(3) }
            withTimeout(35_000) {
                while (app.routine.state.value.record.session?.phase != WorkPhase.Walking) {
                    locations.fix(work.latitude + 0.01); delay(500)
                }
            }
            waitFor { postedOffset(0) }
            assertTrue(app.notifications.state.value.leaveByCountdownEnabled)
            val deadline = app.routine.state.value.record.session!!.deadline!!
            assertTrue(deadline.isAfter(Instant.now()))
            withTimeout(35_000) {
                while (app.routine.state.value.record.session?.phase != WorkPhase.AtWork) {
                    locations.fix(work.latitude); delay(500)
                }
            }
            waitFor { postedOffset(3) }
            assertNull(app.routine.state.value.record.session!!.deadline)
            val now = Instant.now()
            val finalWalk = app.routine.state.value.record.session!!.copy(phase = WorkPhase.Walking,
                exitAt = now, deadline = now.plusSeconds(10), deadlineElapsed = SystemClock.elapsedRealtime() + 10_000)
            withContext(Dispatchers.Main) { assertTrue(app.routine.changeSession(finalWalk)) }
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            shell("input keyevent 223")
            shell("dumpsys battery unplug")
            shell("dumpsys deviceidle force-idle")
            waitFor { context.getSystemService(android.os.PowerManager::class.java).isDeviceIdleMode }
            waitFor { app.routine.state.value.record.session == null &&
                manager.activeNotifications.none { it.id == DepartureNotifications.NOTIFICATION_ID } }
            assertTrue(app.routine.state.value.record.routine.enabled)
            assertNotNull(app.routine.state.value.nextCheck)
            assertTrue(notificationPreferences.preferences.first().leaveByCountdownEnabled)
        } finally {
            shell("dumpsys deviceidle unforce")
            shell("dumpsys battery reset")
            shell("input keyevent 224")
            shell("wm dismiss-keyguard")
            instrumentation.runOnMainSync { app.notifications.stop() }
            waitFor { !app.notifications.state.value.saving }
            preferences.update { original.copy(session = null) }
            notificationPreferences.setLeaveByCountdownEnabled(originalLeaveBy)
            locations.removeTestProvider(LocationManager.FUSED_PROVIDER)
            shell("appops set ${context.packageName} android:mock_location default")
            scenario.close()
        }
    }

    @Test fun restoredWalkExpiresWhileWaitingForLocationAndCannotBeRevivedByALateReturn() = runBlocking {
        access()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val preferences = WorkRoutinePreferences(context.journeyDataStore)
        val original = preferences.records.first()
        waitFor { app.routine.state.value.ready && app.notifications.state.value.ready }
        instrumentation.runOnMainSync { app.notifications.stop() }
        waitFor { !app.notifications.state.value.saving && app.routine.state.value.record.session == null }
        val locations = mockProvider()
        try {
            val now = Instant.now()
            val session = WorkSession(work, 1, WorkPhase.Walking, now.minusSeconds(57), now.plusSeconds(3),
                SystemClock.elapsedRealtime() + 3000, app.routine.bootCount)
            preferences.update { RoutineRecord(WorkRoutine(true, work), session) }
            waitFor { app.routine.state.value.record.session?.id == session.id }
            instrumentation.runOnMainSync { app.routine.startService(WorkRoutineController.RESTORE) }
            withTimeout(7000) { waitFor { app.routine.state.value.record.session == null } }
            locations.fix(work.latitude)
            delay(500)
            assertNull(app.routine.state.value.record.session)
            assertTrue(manager.activeNotifications.none { it.id == DepartureNotifications.NOTIFICATION_ID })
        } finally {
            instrumentation.runOnMainSync { app.notifications.stop() }
            waitFor { !app.notifications.state.value.saving }
            preferences.update { original.copy(session = null) }
            locations.removeTestProvider(LocationManager.FUSED_PROVIDER)
            shell("appops set ${context.packageName} android:mock_location default")
            scenario.close()
        }
    }

    @Test fun outsideCheckStopsWithoutFetchingDeparturesOrPromotingTheNotification() = runBlocking {
        access()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val preferences = WorkRoutinePreferences(context.journeyDataStore)
        val original = preferences.records.first()
        waitFor { app.routine.state.value.ready && app.notifications.state.value.ready && app.departures.state.value.updatedAt != null }
        instrumentation.runOnMainSync { app.notifications.stop() }
        waitFor { !app.notifications.state.value.saving }
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        val requests = app.requests.get()
        val locations = mockProvider()
        try {
            locations.fix(work.latitude + 0.02)
            val session = WorkSession(work, 10, bootCount = app.routine.bootCount)
            preferences.update { RoutineRecord(WorkRoutine(true, work), session) }
            waitFor { app.routine.state.value.record.session?.id == session.id }
            shell("input keyevent 223")
            val alarm = PendingIntent.getBroadcast(context, 99,
                Intent(context, WorkRoutineReceiver::class.java).setAction(WorkRoutineController.RESTORE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            context.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 1000, alarm)
            waitFor { app.routine.state.value.record.session == null }
            waitFor { manager.activeNotifications.none { it.id == DepartureNotifications.NOTIFICATION_ID } }
            assertEquals(requests, app.requests.get())
            assertTrue(app.routine.state.value.record.outcome!!.contains("Absent"))
        } finally {
            shell("input keyevent 224")
            shell("wm dismiss-keyguard")
            instrumentation.runOnMainSync { app.notifications.stop() }
            waitFor { !app.notifications.state.value.saving }
            preferences.update { original.copy(session = null) }
            locations.removeTestProvider(LocationManager.FUSED_PROVIDER)
            shell("appops set ${context.packageName} android:mock_location default")
            scenario.close()
        }
    }
}
