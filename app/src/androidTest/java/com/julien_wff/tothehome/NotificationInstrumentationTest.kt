package com.julien_wff.tothehome

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.SystemClock
import android.view.View
import android.widget.Chronometer
import android.widget.TextView
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.data.NotificationPreferencesStore
import com.julien_wff.tothehome.domain.*
import com.julien_wff.tothehome.notifications.*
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
        val native = renderer.build(content, NotificationStyle.LiveUpdate)
        assertTrue(native.hasPromotableCharacteristics())
        assertNull(native.contentView)
        assertTrue(native.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
        assertFalse(native.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals("7 min", native.shortCriticalText)
        assertEquals(now.plusSeconds(420).toEpochMilli(), native.`when`)
        val nativeText = native.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)!!
        assertTrue(nativeText.contains("Puis"))
        assertNull(native.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
        assertEquals(content.line + " · " + content.direction,
            native.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        content.followingTimes.forEach { assertTrue(nativeText.contains(it)) }
        assertEquals(1, native.actions.size)

        val custom = renderer.build(content, NotificationStyle.Custom)
        assertFalse(custom.hasPromotableCharacteristics())
        assertFalse(custom.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
        assertNotNull(custom.contentView)
        assertNotNull(custom.bigContentView)
        val expanded = custom.bigContentView.apply(context, null)
        assertEquals(content.time, expanded.findViewById<TextView>(R.id.notification_time).text.toString())
        val timer = expanded.findViewById<Chronometer>(R.id.notification_countdown)
        assertTrue(timer.isCountDown)
        assertEquals(View.VISIBLE, timer.visibility)
        assertTrue(timer.base > SystemClock.elapsedRealtime())
        assertTrue(expanded.findViewById<TextView>(R.id.notification_following_3).text.isNotBlank())
        val darkBadge = renderer.build(content.copy(lineColor = "002244", lineTextColor = ""), NotificationStyle.Custom)
            .bigContentView.apply(context, null).findViewById<TextView>(R.id.notification_line)
        assertEquals(android.graphics.Color.WHITE, darkBadge.currentTextColor)
        val lightBadge = renderer.build(content.copy(lineColor = "FFFF00", lineTextColor = "FFFFFF"), NotificationStyle.Custom)
            .bigContentView.apply(context, null).findViewById<TextView>(R.id.notification_line)
        assertEquals(android.graphics.Color.BLACK, lightBadge.currentTextColor)

        val stale = renderer.build(DepartureNotificationContent.from(state, now.plusSeconds(181)), NotificationStyle.LiveUpdate)
        assertFalse(stale.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertFalse(stale.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
        val customStale = renderer.build(DepartureNotificationContent.from(state, now.plusSeconds(181)), NotificationStyle.Custom)
        assertEquals(View.GONE, customStale.bigContentView.apply(context, null)
            .findViewById<Chronometer>(R.id.notification_countdown).visibility)
    }

    /** Opt-in physical-device probe; never changes the saved journey or monitoring preferences. */
    @Test fun samsungLiveUpdateHardwareProbe() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("samsungProbe") == "true")
        val renderer = DepartureNotifications(context)
        renderer.createChannel()
        val content = DepartureNotificationContent.from(fixture(), Instant.now()).copy(
            station = "Test Now Bar · Asnières-sur-Seine", direction = "Ermont - Eaubonne")
        val id = 9199
        try {
            manager.notify(id, renderer.build(content, NotificationStyle.LiveUpdate))
            SystemClock.sleep(2000)
            val posted = manager.activeNotifications.single { it.id == id }.notification
            assertTrue("Framework must promote the live fixture", posted.flags and Notification.FLAG_PROMOTED_ONGOING != 0)
            // Hold the real SystemUI card for the external read-only check and visual review.
            val hold = InstrumentationRegistry.getArguments().getString("holdMs")?.toLong() ?: 0L
            val until = SystemClock.elapsedRealtime() + hold.coerceIn(0, 55000)
            while (SystemClock.elapsedRealtime() < until) {
                SystemClock.sleep(1000)
                manager.notify(id, renderer.build(content, NotificationStyle.LiveUpdate))
            }
        } finally {
            manager.cancel(id)
        }
    }

    @Test fun styleAndBootBoundSessionSurviveDataStoreReopening() = runBlocking {
        val file = File(context.cacheDir, "notification-" + UUID.randomUUID() + ".preferences_pb")
        var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = NotificationPreferencesStore(PreferenceDataStoreFactory.create(scope = scope) { file })
            assertEquals(NotificationPreferences(), store.preferences.first())
            store.setStyle(NotificationStyle.Custom)
            store.setEnabledBootCount(7)
            scope.cancel()
            scope.coroutineContext.job.join()
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val reopened = NotificationPreferencesStore(PreferenceDataStoreFactory.create(scope = scope) { file })
            val saved = reopened.preferences.first()
            assertEquals(NotificationStyle.Custom, saved.style)
            assertTrue(saved.isEnabled(7))
            assertFalse(saved.isEnabled(8))
            reopened.setEnabledBootCount(null)
            assertFalse(reopened.preferences.first().isEnabled(7))
            assertEquals(NotificationStyle.Custom, reopened.preferences.first().style)
        } finally {
            scope.cancel()
            scope.coroutineContext.job.join()
            file.delete()
        }
    }

    @Test fun monitoringContinuesAfterActivityClosesAndSwitchesStyleWithoutDuplicateRequests() {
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
            scenario.onActivity { app.notifications.setStyle(NotificationStyle.Custom) }
            waitFor { manager.activeNotifications.firstOrNull { it.id == DepartureNotifications.NOTIFICATION_ID }
                ?.notification?.contentView != null }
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
            instrumentation.runOnMainSync { app.notifications.setEnabled(true) }
            waitFor { manager.activeNotifications.any { it.id == DepartureNotifications.NOTIFICATION_ID } }
            manager.activeNotifications.single { it.id == DepartureNotifications.NOTIFICATION_ID }
                .notification.deleteIntent.send()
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
            override suspend fun setStyle(style: NotificationStyle) { values.value = values.value.copy(style = style) }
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

    private fun waitFor(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 8_000
        while (!condition() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
        assertTrue("Condition did not become true before timeout", condition())
    }
}
