package com.julien_wff.gotime

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.SystemClock
import android.graphics.Color
import android.view.View
import android.widget.Chronometer
import android.widget.RemoteViews
import android.widget.TextView
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.gotime.data.NotificationPreferencesStore
import com.julien_wff.gotime.data.JourneyPreferences
import com.julien_wff.gotime.domain.*
import com.julien_wff.gotime.notifications.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
@Suppress("DEPRECATION") // Inspect RemoteViews on the notification built by the framework.
class NotificationInstrumentationTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val app get() = context.applicationContext as FixtureApplication

    private fun fixture(now: Instant = Instant.now()): DepartureBoardState =
        DepartureBoardState((1..4).map {
            Departure(it.toString(), now.plusSeconds(it * 420L), now.plusSeconds(it * 420L),
                now, now.plusSeconds(600), "", "", "5", "", true, 0, false)
        }, updatedAt = now)

    @Test fun notificationBuildersUseCorrectPromotionAndTimerProperties() {
        val renderer = DepartureNotifications(context)
        renderer.createChannel()
        val now = Instant.now()
        val state = fixture(now)
        val content = DepartureNotificationContent.from(state, now)
        val native = renderer.build(content, locked = false)
        assertEquals(Notification.CATEGORY_SERVICE, renderer.checking().category)
        assertEquals(Notification.CATEGORY_STATUS, native.category)
        assertTrue(native.hasPromotableCharacteristics())
        assertNull(native.contentView)
        assertNull(native.bigContentView)
        assertNull(native.headsUpContentView)
        assertFalse(native.extras.containsKey("android.ongoingActivityNoti.style"))
        assertFalse(native.extras.containsKey("android.ongoingActivityNoti.nowbarRemoteView"))
        assertTrue(native.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
        assertFalse(native.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals("7 min", native.shortCriticalText)
        assertEquals(now.plusSeconds(420).toEpochMilli(), native.`when`)
        val nativeText = native.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)!!
        assertTrue(nativeText.contains("Puis"))
        assertNull(native.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
        assertEquals("7 min", native.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        val nextMinute = renderer.build(DepartureNotificationContent.from(state, now.plusSeconds(60)), locked = false)
        assertEquals("6 min", nextMinute.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("6 min", nextMinute.shortCriticalText)
        val locked = renderer.build(content, locked = true)
        assertEquals(content.line + " · " + content.direction,
            locked.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("7 min", locked.shortCriticalText)
        content.followingTimes.forEach { assertTrue(nativeText.contains(it)) }
        assertEquals(1, native.actions.size)

        val stale = renderer.build(DepartureNotificationContent.from(state, now.plusSeconds(181)), locked = false)
        assertFalse(stale.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue("An active monitoring session must remain promotable when data expires",
            stale.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
        assertEquals("4 min", stale.shortCriticalText)
        assertEquals("4 min", stale.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
    }

    @Test fun samsungExpandedViewKeepsNativePromotionAndProvidesCountdownAndActions() {
        val renderer = DepartureNotifications(context)
        renderer.createChannel()
        val now = Instant.now()
        val content = DepartureNotificationContent.from(fixture(now), now)
        val notification = renderer.build(content)
        renderer.addSamsungNowBarView(notification, content)
        assertTrue(notification.hasPromotableCharacteristics())
        assertNull(notification.contentView)
        assertNull(notification.bigContentView)
        assertFalse(notification.extras.containsKey("android.ongoingActivityNoti.style"))
        assertFalse(notification.extras.containsKey("android.ongoingActivityNoti.nowbarRemoteView"))
        val expanded = notification.extras.getParcelable(
            DepartureNotifications.SAMSUNG_EXPANDED_VIEW, RemoteViews::class.java)!!.apply(context, null)
        assertEquals(content.time, expanded.findViewById<TextView>(R.id.notification_time).text.toString())
        val timer = expanded.findViewById<Chronometer>(R.id.notification_countdown)
        assertTrue(timer.isCountDown)
        assertEquals(View.VISIBLE, timer.visibility)
        assertTrue(timer.base > SystemClock.elapsedRealtime())
        assertTrue(expanded.findViewById<TextView>(R.id.notification_following_3).text.isNotBlank())
        assertTrue(expanded.hasOnClickListeners())
        assertTrue(expanded.findViewById<TextView>(R.id.notification_stop).hasOnClickListeners())
        assertEquals(1, notification.actions.size)
        for ((background, supplied, expected) in listOf(
            Triple("002244", "", android.graphics.Color.WHITE),
            Triple("FFFF00", "FFFFFF", android.graphics.Color.BLACK),
        )) {
            val variant = content.copy(lineColor = background, lineTextColor = supplied)
            val built = renderer.build(variant)
            renderer.addSamsungNowBarView(built, variant)
            val view = built.extras.getParcelable(
                DepartureNotifications.SAMSUNG_EXPANDED_VIEW, RemoteViews::class.java)!!.apply(context, null)
            assertEquals(expected, view.findViewById<TextView>(R.id.notification_line).currentTextColor)
        }
        val stale = DepartureNotificationContent.from(fixture(now), now.plusSeconds(181))
        val fallback = renderer.build(stale)
        renderer.addSamsungNowBarView(fallback, stale)
        assertTrue(fallback.extras.containsKey(DepartureNotifications.SAMSUNG_EXPANDED_VIEW))
    }

    @Test fun ambientCountdownUpdatesWhenTheNotificationIsReappliedAtAMinuteBoundary() {
        val renderer = DepartureNotifications(context)
        renderer.createChannel()
        val now = Instant.now()
        val state = fixture(now)
        fun ambientView(at: Instant): RemoteViews {
            val content = DepartureNotificationContent.from(state, at)
            val notification = renderer.build(content, ambient = true)
            renderer.addSamsungNowBarView(notification, content, ambient = true)
            return notification.extras.getParcelable(
                DepartureNotifications.SAMSUNG_EXPANDED_VIEW, RemoteViews::class.java)!!
        }
        val view = ambientView(now).apply(context, null)
        val minutes = view.findViewById<TextView>(R.id.notification_countdown_minutes)
        assertEquals("7 min", minutes.text.toString())
        ambientView(now.plusSeconds(60)).reapply(context, view)
        assertEquals("6 min", minutes.text.toString())
        ambientView(now.plusSeconds(181)).reapply(context, view)
        assertEquals(View.GONE, minutes.visibility)
    }

    @Test fun sessionRemainsPromotableAcrossUnavailableDataAndAmbientRendering() {
        val renderer = DepartureNotifications(context)
        renderer.createChannel()
        val now = Instant.now()
        val fresh = fixture(now)
        val cases = listOf(fresh, fresh.copy(error = "offline"),
            fresh.copy(departures = fresh.departures.map { it.copy(recorded = now.minusSeconds(181)) }),
            fresh.copy(departures = fresh.departures.map { it.copy(predicted = false) }),
            DepartureBoardState(), fresh.copy(departures = emptyList()), fresh)
        cases.forEachIndexed { index, state ->
            val content = DepartureNotificationContent.from(state, now)
            for (ambient in listOf(false, true)) {
                val notification = renderer.build(content, ambient)
                renderer.addSamsungNowBarView(notification, content, ambient)
                assertTrue(notification.hasPromotableCharacteristics())
                assertTrue(notification.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
                assertNull(notification.contentView)
                assertNull(notification.bigContentView)
                val view = notification.extras.getParcelable(
                    DepartureNotifications.SAMSUNG_EXPANDED_VIEW, RemoteViews::class.java)!!.apply(context, null)
                val live = index == 0 || index == cases.lastIndex
                assertEquals(if (live && !ambient) View.VISIBLE else View.GONE,
                    view.findViewById<View>(R.id.notification_countdown).visibility)
                assertEquals(if (live && ambient) View.VISIBLE else View.GONE,
                    view.findViewById<View>(R.id.notification_countdown_minutes).visibility)
                assertEquals(if (content.time == null) View.GONE else View.VISIBLE,
                    view.findViewById<View>(R.id.notification_time).visibility)
                assertNull(view.background)
                assertNull(view.backgroundTintList)
                if (ambient) {
                    assertEquals(context.getColor(R.color.notification_ambient_ink),
                        view.findViewById<TextView>(R.id.notification_time).currentTextColor)
                }
                content.following.forEachIndexed { row, text ->
                    val id = listOf(R.id.notification_following_1, R.id.notification_following_2,
                        R.id.notification_following_3)[row]
                    assertEquals(text, view.findViewById<TextView>(id).text.toString())
                    assertEquals(View.VISIBLE, view.findViewById<View>(id).visibility)
                }
                if (index == 1 || index == 2) {
                    assertNotNull(content.message)
                    assertEquals(content.pillCountdownMinutes?.let { "$it min" }, notification.shortCriticalText)
                    assertEquals(View.VISIBLE, view.findViewById<View>(R.id.notification_message).visibility)
                }
            }
        }
    }

    @Test fun staleAndFailedSessionsRecoverAndToggleWithoutRestartingTheProcess() = runBlocking {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { app.notifications.state.value.ready && app.departures.state.value.updatedAt != null }
        val original = app.journeys.journey.first()
        val pid = android.os.Process.myPid()
        fun posted() = manager.activeNotifications.singleOrNull { it.id == DepartureNotifications.NOTIFICATION_ID }?.notification
        suspend fun response(label: String, stale: Boolean = false, failed: Boolean = false) {
            // Leave room for Android's per-package enqueue limit after rapid stop/start updates.
            delay(1_100)
            app.predictionAgeSeconds = if (stale) 181 else 0
            app.failDepartures = failed
            val journey = original.copy(stop = original.stop.copy(name = "Fixture $label", monitoringRef = "fixture:$label"))
            app.journeys.save(journey)
            waitFor { app.departures.state.value.let { it.journey == journey && !it.refreshing &&
                (if (failed) it.error != null else it.updatedAt != null) } }
        }
        try {
            instrumentation.runOnMainSync { app.notifications.setEnabled(true) }
            waitFor { posted()?.shortCriticalText != null }
            for ((index, failed) in listOf(false, true, false).withIndex()) {
                response("response $index", stale = !failed, failed = failed)
                waitFor { (if (failed) posted()?.shortCriticalText == null else posted()?.shortCriticalText != null) && posted()?.extras
                    ?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.contains("automatique") == true }
                assertTrue(posted()!!.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
                assertTrue(posted()!!.hasPromotableCharacteristics())
                instrumentation.runOnMainSync { app.notifications.setEnabled(false) }
                waitFor { !app.notifications.state.value.saving && !app.notifications.state.value.enabled && posted() == null }
                instrumentation.runOnMainSync { app.notifications.setEnabled(true) }
                waitFor { !app.notifications.state.value.saving && posted()?.hasPromotableCharacteristics() == true }
                assertTrue(posted()!!.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
                response("recovery $index")
                waitFor { posted()?.shortCriticalText != null && posted()?.extras
                    ?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.contains("automatique") == false }
                assertEquals(1, manager.activeNotifications.count { it.id == DepartureNotifications.NOTIFICATION_ID })
            }
            assertEquals(pid, android.os.Process.myPid())
        } finally {
            instrumentation.runOnMainSync { app.notifications.stop() }
            app.predictionAgeSeconds = 0
            app.failDepartures = false
            app.journeys.save(original)
            scenario.close()
            waitFor { !app.notifications.state.value.saving && posted() == null }
        }
    }

    @Test fun repeatedUnlocksRefreshTheBackgroundNotificationImmediately() = runBlocking {
        org.junit.Assume.assumeTrue(android.os.Build.FINGERPRINT.contains("generic") ||
            android.os.Build.MODEL.contains("sdk"))
        fun shell(command: String) {
            instrumentation.uiAutomation.executeShellCommand(command).use {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().use { reader -> reader.readText() }
            }
        }
        val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)
        fun title() = manager.activeNotifications.singleOrNull {
            it.id == DepartureNotifications.NOTIFICATION_ID
        }?.notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        suspend fun promptly(label: String, condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 2_000
            while (!condition() && SystemClock.elapsedRealtime() < deadline) delay(50)
            assertTrue("$label: locked=${keyguard.isKeyguardLocked}, title=${title()}", condition())
        }
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        shell("input keyevent 224")
        shell("wm dismiss-keyguard")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitFor { app.notifications.state.value.ready && app.departures.state.value.updatedAt != null }
            instrumentation.runOnMainSync { app.notifications.setEnabled(true) }
            waitFor { title()?.matches(Regex("[0-9]+ min")) == true }
            shell("input keyevent 3")
            repeat(5) { cycle ->
                delay(1_100)
                shell("input keyevent 223")
                delay(500)
                shell("input keyevent 224")
                awaitKeyguard(keyguard, true)
                promptly("lock $cycle") { title()?.matches(Regex("[0-9]+ min")) == false }
                shell("wm dismiss-keyguard")
                awaitKeyguard(keyguard, false)
                promptly("unlock $cycle") { title()?.matches(Regex("[0-9]+ min")) == true }
            }
        } finally {
            instrumentation.runOnMainSync { app.notifications.stop() }
            shell("input keyevent 224")
            shell("wm dismiss-keyguard")
            scenario.close()
        }
    }

    @Test fun stopDuringEnableCannotRestartMonitoringAfterTheSaveCompletes() {
        var starts = 0
        val fakeContext = object : ContextWrapper(context) {
            override fun checkSelfPermission(permission: String) = PackageManager.PERMISSION_GRANTED
            override fun startForegroundService(service: Intent): ComponentName? { starts++; return null }
            override fun stopService(service: Intent) = true
        }
        val values = MutableStateFlow(NotificationPreferences())
        val enableStarted = CompletableDeferred<Unit>()
        val releaseEnable = CompletableDeferred<Unit>()
        val preferences = object : NotificationPreferencesRepository {
            override val preferences = values
            override suspend fun setLeaveByCountdownEnabled(enabled: Boolean) {
                values.value = values.value.copy(leaveByCountdownEnabled = enabled)
            }
            override suspend fun setEnabledBootCount(bootCount: Int?) {
                if (bootCount != null) { enableStarted.complete(Unit); releaseEnable.await() }
                values.value = values.value.copy(enabledBootCount = bootCount)
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = NotificationController(fakeContext, preferences, scope)
        try {
            waitFor { controller.state.value.ready }
            instrumentation.runOnMainSync { controller.setEnabled(true) }
            waitFor { enableStarted.isCompleted }
            instrumentation.runOnMainSync { controller.stop() }
            assertTrue("The pending enable must still keep the switch busy", controller.state.value.saving)
            releaseEnable.complete(Unit)
            waitFor { !controller.state.value.saving }
            assertEquals(0, starts)
            assertFalse(controller.state.value.enabled)
            assertNull(values.value.enabledBootCount)
        } finally { scope.cancel() }
    }

    @Test fun failedServiceStartRollsBackAndCanBeRetriedInTheSameProcess() {
        var failStart = true
        var starts = 0
        val fakeContext = object : ContextWrapper(context) {
            override fun checkSelfPermission(permission: String) = PackageManager.PERMISSION_GRANTED
            override fun startForegroundService(service: Intent): ComponentName? {
                starts++
                if (failStart) throw IllegalStateException("Synthetic service start failure")
                return null
            }
            override fun stopService(service: Intent) = true
        }
        val values = MutableStateFlow(NotificationPreferences())
        val preferences = object : NotificationPreferencesRepository {
            override val preferences = values
            override suspend fun setLeaveByCountdownEnabled(enabled: Boolean) {
                values.value = values.value.copy(leaveByCountdownEnabled = enabled)
            }
            override suspend fun setEnabledBootCount(bootCount: Int?) {
                values.value = values.value.copy(enabledBootCount = bootCount)
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = NotificationController(fakeContext, preferences, scope)
        try {
            waitFor { controller.state.value.ready }
            instrumentation.runOnMainSync { controller.setEnabled(true) }
            waitFor { !controller.state.value.saving }
            assertFalse(controller.state.value.enabled)
            assertNull(values.value.enabledBootCount)
            assertNotNull("Rollback must not hide the service start error", controller.state.value.error)
            failStart = false
            instrumentation.runOnMainSync { controller.setEnabled(true) }
            waitFor { !controller.state.value.saving && controller.state.value.enabled }
            assertNull(controller.state.value.error)
            assertEquals(2, starts)
        } finally { scope.cancel() }
    }

    /** Opt-in physical-device probe; never changes the saved journey or monitoring preferences. */
    @Test fun samsungLiveUpdateHardwareProbe() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("samsungProbe") == "true")
        val renderer = DepartureNotifications(context)
        renderer.createChannel()
        val now = Instant.now()
        val board = fixture(now)
        val travelMinutes = if (InstrumentationRegistry.getArguments().getString("leaveBy") == "true") 1 else null
        val stages = listOf(board,
            board.copy(departures = board.departures.map { it.copy(recorded = now.minusSeconds(181)) }),
            board.copy(error = "Synthetic offline response"), board.copy(departures = emptyList()), board)
        val id = 9199
        try {
            stages.forEachIndexed { index, state ->
                val content = DepartureNotificationContent.from(state, Instant.now(), travelMinutes).copy(
                    station = "Test Now Bar · Asnières-sur-Seine", direction = "Ermont - Eaubonne")
                val ambient = !context.getSystemService(android.os.PowerManager::class.java).isInteractive
                manager.notify(id, renderer.build(content, ambient))
                SystemClock.sleep(2000)
                val posted = manager.activeNotifications.single { it.id == id }.notification
                assertTrue("Framework must keep stage $index promoted",
                    posted.flags and Notification.FLAG_PROMOTED_ONGOING != 0)
                assertTrue(posted.extras.containsKey(DepartureNotifications.SAMSUNG_EXPANDED_VIEW))
            }
            // Hold the real SystemUI card for the external read-only check and visual review.
            val hold = InstrumentationRegistry.getArguments().getString("holdMs")?.toLong() ?: 0L
            val until = SystemClock.elapsedRealtime() + hold.coerceIn(0, 180000)
            var last: Pair<DepartureNotificationContent, Boolean>? = null
            while (SystemClock.elapsedRealtime() < until) {
                SystemClock.sleep(1000)
                val content = DepartureNotificationContent.from(board, Instant.now(), travelMinutes).copy(
                    station = "Test Now Bar · Asnières-sur-Seine", direction = "Ermont - Eaubonne")
                val ambient = !context.getSystemService(android.os.PowerManager::class.java).isInteractive
                val presentation = content to ambient
                if (presentation != last) {
                    manager.notify(id, renderer.build(content, ambient))
                    last = presentation
                }
            }
        } finally {
            manager.cancel(id)
        }
    }

    @Test fun legacyStyleIsIgnoredAndJourneyAndSessionSurviveDataStoreReopening() = runBlocking {
        val file = File(context.cacheDir, "notification-" + UUID.randomUUID() + ".preferences_pb")
        var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
            val store = NotificationPreferencesStore(dataStore)
            assertEquals(NotificationPreferences(), store.preferences.first())
            val journey = Journey.Default.copy(stop = Journey.Default.stop.copy(name = "Saved station"))
            JourneyPreferences(dataStore).save(journey)
            dataStore.edit { it[stringPreferencesKey("notification_style")] = "Custom" }
            store.setEnabledBootCount(7)
            store.setLeaveByCountdownEnabled(true)
            scope.cancel()
            scope.coroutineContext.job.join()
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val reopenedDataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
            val reopened = NotificationPreferencesStore(reopenedDataStore)
            val saved = reopened.preferences.first()
            assertEquals(journey, JourneyPreferences(reopenedDataStore).journey.first())
            assertTrue(saved.isEnabled(7))
            assertFalse(saved.isEnabled(8))
            assertTrue(saved.leaveByCountdownEnabled)
            reopened.setEnabledBootCount(null)
            assertFalse(reopened.preferences.first().isEnabled(7))
            assertTrue(reopened.preferences.first().leaveByCountdownEnabled)
            assertEquals(journey, JourneyPreferences(reopenedDataStore).journey.first())
        } finally {
            scope.cancel()
            scope.coroutineContext.job.join()
            file.delete()
        }
    }

    @Test fun monitoringContinuesAfterActivityClosesWithoutDuplicateRequestsAndStopsOnUserActions() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitFor { app.notifications.state.value.ready && app.departures.state.value.updatedAt != null }
            scenario.onActivity { app.notifications.setEnabled(true) }
            waitFor { manager.activeNotifications.any { it.id == DepartureNotifications.NOTIFICATION_ID } }
            val requests = app.requests.get()
            scenario.moveToState(Lifecycle.State.CREATED)
            SystemClock.sleep(1_200)
            assertTrue(app.notifications.state.value.enabled)
            assertEquals(requests, app.requests.get())
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertEquals(1, manager.activeNotifications.count { it.id == DepartureNotifications.NOTIFICATION_ID })
            assertEquals(requests, app.requests.get())
            scenario.close()
            SystemClock.sleep(1_200)
            val posted = manager.activeNotifications.single { it.id == DepartureNotifications.NOTIFICATION_ID }
            assertTrue(app.notifications.state.value.enabled)
            posted.notification.actions.single().actionIntent.send()
            waitFor { !app.notifications.state.value.enabled && manager.activeNotifications.none {
                it.id == DepartureNotifications.NOTIFICATION_ID } }
            waitFor { !app.notifications.state.value.saving }
            ActivityScenario.launch(MainActivity::class.java).use { reopened ->
                reopened.onActivity { app.notifications.setEnabled(true) }
                waitFor { manager.activeNotifications.any { it.id == DepartureNotifications.NOTIFICATION_ID } }
                manager.activeNotifications.single { it.id == DepartureNotifications.NOTIFICATION_ID }
                    .notification.deleteIntent.send()
            }
            waitFor { !app.notifications.state.value.enabled && manager.activeNotifications.none {
                it.id == DepartureNotifications.NOTIFICATION_ID } }
            SystemClock.sleep(1_200)
            assertTrue(manager.activeNotifications.none { it.id == DepartureNotifications.NOTIFICATION_ID })
        } finally {
            instrumentation.runOnMainSync { app.notifications.stop() }
            scenario.close()
        }
    }

    @Test fun blockedNotificationPermissionDoesNotStartAnInvisibleService() {
        var starts = 0
        val deniedContext = object : ContextWrapper(context) {
            override fun checkSelfPermission(permission: String): Int =
                if (permission == Manifest.permission.POST_NOTIFICATIONS) PackageManager.PERMISSION_DENIED
                else super.checkSelfPermission(permission)
            override fun startForegroundService(service: Intent): ComponentName? {
                starts++
                return null
            }
        }
        val values = MutableStateFlow(NotificationPreferences())
        val preferences = object : NotificationPreferencesRepository {
            override val preferences = values
            override suspend fun setLeaveByCountdownEnabled(enabled: Boolean) {
                values.value = values.value.copy(leaveByCountdownEnabled = enabled)
            }
            override suspend fun setEnabledBootCount(bootCount: Int?) {
                values.value = values.value.copy(enabledBootCount = bootCount)
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = NotificationController(deniedContext, preferences, scope)
        try {
            waitFor { controller.state.value.ready }
            instrumentation.runOnMainSync {
                controller.reconcile()
                controller.setEnabled(true)
            }
            assertFalse(controller.canNotify())
            assertFalse(controller.state.value.enabled)
            assertNull(values.value.enabledBootCount)
            assertEquals(0, starts)
        } finally {
            scope.cancel()
        }
    }

    @Test fun leaveBySettingDoesNotStartMonitoringAndFailedSaveCanBeRetried() {
        var starts = 0
        var failSave = true
        val fakeContext = object : ContextWrapper(context) {
            override fun checkSelfPermission(permission: String) = PackageManager.PERMISSION_DENIED
            override fun startForegroundService(service: Intent): ComponentName? { starts++; return null }
            override fun stopService(service: Intent) = true
        }
        val values = MutableStateFlow(NotificationPreferences())
        val preferences = object : NotificationPreferencesRepository {
            override val preferences = values
            override suspend fun setEnabledBootCount(bootCount: Int?) {
                values.value = values.value.copy(enabledBootCount = bootCount)
            }
            override suspend fun setLeaveByCountdownEnabled(enabled: Boolean) {
                if (failSave) throw java.io.IOException("Synthetic save failure")
                values.value = values.value.copy(leaveByCountdownEnabled = enabled)
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = NotificationController(fakeContext, preferences, scope)
        try {
            waitFor { controller.state.value.ready }
            instrumentation.runOnMainSync { controller.setLeaveByCountdownEnabled(true) }
            waitFor { !controller.state.value.saving }
            assertNotNull(controller.state.value.error)
            assertFalse(controller.state.value.leaveByCountdownEnabled)
            failSave = false
            instrumentation.runOnMainSync { controller.setLeaveByCountdownEnabled(true) }
            waitFor { !controller.state.value.saving && controller.state.value.leaveByCountdownEnabled }
            assertNull(controller.state.value.error)
            assertFalse(controller.state.value.enabled)
            assertEquals(0, starts)
            instrumentation.runOnMainSync { controller.stop() }
            waitFor { !controller.state.value.saving }
            assertTrue(values.value.leaveByCountdownEnabled)
        } finally { scope.cancel() }
    }

    @Test fun leaveByRenderingPairsTrainTimesAndCountdownsOnNativeAndAmbientViews() {
        val renderer = DepartureNotifications(context)
        renderer.createChannel()
        val now = Instant.now()
        val board = fixture(now)
        val content = DepartureNotificationContent.from(board, now, 1)
        for (locked in listOf(false, true)) {
            val notification = renderer.build(content, locked = locked)
            assertEquals(if (locked) "Partir dans 4 min" else "4 min",
                notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertEquals(if (locked) null else "4 min", notification.shortCriticalText)
            assertFalse(notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
            assertEquals("Train de ${content.time} · Voie 5 · À l'heure",
                notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
            assertEquals(R.drawable.ic_leave_notification, notification.smallIcon.resId)
        }
        assertEquals(R.drawable.ic_departure_notification, renderer.build(
            DepartureNotificationContent.from(board, now)).smallIcon.resId)
        for (ambient in listOf(false, true)) {
            val built = renderer.build(content, ambient, locked = true)
            renderer.addSamsungNowBarView(built, content, ambient)
            val view = built.extras.getParcelable(
                DepartureNotifications.SAMSUNG_EXPANDED_VIEW, RemoteViews::class.java)!!.apply(context, null)
            for (state in listOf(board, board.copy(departures = board.departures.map {
                it.copy(recorded = now.minusSeconds(181)) }), board.copy(error = "offline"),
                board.copy(departures = emptyList()), board)) {
                val updated = DepartureNotificationContent.from(state, now, 1)
                val notification = renderer.build(updated, ambient, locked = true)
                assertNull(notification.shortCriticalText)
                assertEquals(updated.countdownMinutes?.let { "Partir dans $it min" } ?: "Départ automatique",
                    notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
                renderer.addSamsungNowBarView(notification, updated, ambient)
                notification.extras.getParcelable(DepartureNotifications.SAMSUNG_EXPANDED_VIEW,
                    RemoteViews::class.java)!!.reapply(context, view)
                assertEquals(if (updated.time == null) View.GONE else View.VISIBLE,
                    view.findViewById<View>(R.id.notification_leave_heading).visibility)
                assertEquals(View.GONE, view.findViewById<View>(R.id.notification_train_heading).visibility)
                assertEquals("Partir dans", view.findViewById<TextView>(R.id.notification_leave_label).text.toString())
                if (updated.time != null) {
                    assertEquals("Train de ${updated.time}", view.findViewById<TextView>(R.id.notification_leave_train).text.toString())
                    assertEquals(updated.following.first(), view.findViewById<TextView>(R.id.notification_following_1).text.toString())
                    assertTrue(updated.following.first().startsWith("Train de "))
                    assertTrue(updated.following.first().endsWith("Partir dans 11 min"))
                    val followingText = view.findViewById<TextView>(R.id.notification_following_1)
                    assertEquals(context.getColor(if (ambient) R.color.notification_ambient_secondary else R.color.notification_secondary),
                        followingText.currentTextColor)
                    val styled = followingText.text as? android.text.Spanned
                    val accents = styled?.getSpans(0, styled.length, android.text.style.ForegroundColorSpan::class.java).orEmpty()
                    assertEquals(if (ambient) 0 else 1, accents.size)
                    if (!ambient) {
                        assertEquals(context.getColor(R.color.notification_lime), accents.single().foregroundColor)
                        assertEquals(followingText.text.toString().indexOf("Partir dans"), styled!!.getSpanStart(accents.single()))
                        assertEquals(styled.length, styled.getSpanEnd(accents.single()))
                    }
                    if (ambient) assertEquals("4 min", view.findViewById<TextView>(R.id.notification_leave_minutes).text.toString())
                    else assertEquals("%s", view.findViewById<Chronometer>(R.id.notification_leave_countdown).format)
                }
            }
            val normal = DepartureNotificationContent.from(board, now)
            val normalNotification = renderer.build(normal, ambient)
            renderer.addSamsungNowBarView(normalNotification, normal, ambient)
            normalNotification.extras.getParcelable(DepartureNotifications.SAMSUNG_EXPANDED_VIEW,
                RemoteViews::class.java)!!.reapply(context, view)
            assertEquals(View.GONE, view.findViewById<View>(R.id.notification_leave_heading).visibility)
            assertEquals(View.VISIBLE, view.findViewById<View>(R.id.notification_train_heading).visibility)
            assertEquals(normal.following.first(), view.findViewById<TextView>(R.id.notification_following_1).text.toString())
            built.extras.getParcelable(DepartureNotifications.SAMSUNG_EXPANDED_VIEW,
                RemoteViews::class.java)!!.reapply(context, view)
            assertEquals(View.VISIBLE, view.findViewById<View>(R.id.notification_leave_heading).visibility)
            assertEquals(View.GONE, view.findViewById<View>(R.id.notification_train_heading).visibility)
        }
    }

    private suspend fun awaitKeyguard(keyguard: android.app.KeyguardManager, locked: Boolean) {
        withTimeout(15_000) {
            while (keyguard.isKeyguardLocked != locked) delay(50)
        }
    }

    private fun waitFor(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 8_000
        while (!condition() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
        assertTrue("Condition did not become true before timeout", condition())
    }
}
