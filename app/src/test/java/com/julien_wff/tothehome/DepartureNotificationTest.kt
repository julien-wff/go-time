package com.julien_wff.tothehome

import com.julien_wff.tothehome.data.DeparturesMonitor
import com.julien_wff.tothehome.domain.*
import com.julien_wff.tothehome.notifications.DepartureNotificationContent
import com.julien_wff.tothehome.ui.DeparturesViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class DepartureNotificationTest {
    private val now = Instant.parse("2026-11-21T17:00:00Z")
    private fun row(id: String, seconds: Long = 420, cancelled: Boolean = false, predicted: Boolean = true,
        recorded: Instant? = now, validUntil: Instant? = now.plusSeconds(600)) =
        Departure(id, now.plusSeconds(seconds), now.plusSeconds(seconds), recorded, validUntil,
            "", "ERMU", "5", if (cancelled) "cancelled" else "", predicted, 0, false)
    private fun board(vararg rows: Departure) = DepartureBoardState(rows.toList(), updatedAt = now)

    @Test fun nextUsableDepartureAndThreeFollowingRowsMatchTheBoard() {
        val cancelled = row("cancelled", 60, cancelled = true)
        val content = DepartureNotificationContent.from(board(cancelled, row("next"),
            row("later", 900), row("last", 1200), row("fifth", 1500)), now)
        assertEquals("18:07", content.time)
        assertEquals(now.plusSeconds(420), content.countdownAt)
        assertEquals("Voie 5", content.platform)
        assertEquals(3, content.following.size)
        assertTrue(content.following.first().contains("Supprimé"))
        assertTrue(content.following.none { it.contains("18:07") })
        assertFalse(content.following.any { it.contains("18:25") })
    }

    @Test fun countdownAndTimingDisappearForStaleFailedOrTheoreticalPredictions() {
        val stale = row("stale", recorded = now.minusSeconds(181))
        val theoretical = row("theoretical", predicted = false)
        val cases = listOf(board(stale), board(theoretical),
            board(row("failed")).copy(error = "offline"),
            board(row("missing timestamp", recorded = null)),
            board(row("expired", validUntil = now.minusSeconds(1))),
            board(row("future timestamp", recorded = now.plusSeconds(61))))
        cases.forEach { state ->
            val content = DepartureNotificationContent.from(state, now)
            assertEquals("18:07", content.time)
            assertNull(content.countdownAt)
            assertNotEquals("À l'heure", content.status)
        }
    }

    @Test fun expiryAndRolloverChangeContentWithoutAnotherNetworkResponse() {
        val state = board(row("first", 60), row("second", 600))
        val initial = DepartureNotificationContent.from(state, now)
        assertEquals(initial, DepartureNotificationContent.from(state, now.plusSeconds(1)))
        val rolled = DepartureNotificationContent.from(state, now.plusSeconds(60))
        assertEquals("18:10", rolled.time)
        assertEquals(now.plusSeconds(600), rolled.countdownAt)
        assertNull(DepartureNotificationContent.from(state, now.plusSeconds(181)).countdownAt)
        assertEquals("Aucun départ annoncé", DepartureNotificationContent.from(state, now.plusSeconds(601)).message)
    }

    @Test fun nowBarCountdownUpdatesAtMinuteBoundariesAndStopsWhenStale() {
        val state = board(row("next", 420))
        val initial = DepartureNotificationContent.from(state, now)
        assertEquals(7, initial.countdownMinutes)
        assertEquals(initial, DepartureNotificationContent.from(state, now.plusSeconds(59)))
        val nextMinute = DepartureNotificationContent.from(state, now.plusSeconds(60))
        assertEquals(6, nextMinute.countdownMinutes)
        assertNotEquals(initial, nextMinute)
        val stale = DepartureNotificationContent.from(state, now.plusSeconds(181))
        assertNull(stale.countdownMinutes)
        assertEquals(4, stale.pillCountdownMinutes)
    }

    @Test fun emptyLoadingAndFailedStatesAreDistinctAndHaveNoCountdown() {
        val loading = DepartureNotificationContent.from(DepartureBoardState(), now)
        val empty = DepartureNotificationContent.from(board(), now)
        val failed = DepartureNotificationContent.from(board().copy(error = "offline"), now)
        assertTrue(loading.message!!.startsWith("Recherche"))
        assertEquals("Aucun départ annoncé", empty.message)
        assertTrue(failed.message!!.startsWith("Horaires indisponibles"))
        listOf(loading, empty, failed).forEach { assertNull(it.countdownAt) }
        val cancellations = DepartureNotificationContent.from(board(row("cancelled", cancelled = true)), now)
        assertNull(cancellations.time)
        assertNull(cancellations.countdownAt)
        assertTrue(cancellations.following.single().contains("Supprimé"))
    }

    @Test fun leaveByPillKeepsPlanningCountdownWhenFirstPredictionIsOlderThanFollowingTrains() {
        val state = board(row("next", 1800, recorded = now.minusSeconds(181)), row("following", 2700))
        val content = DepartureNotificationContent.from(state, now, 11)
        assertEquals(17, content.countdownMinutes)
        assertEquals(now.plusSeconds(1020), content.countdownAt)
        assertNotNull(content.message)
        assertEquals("Partir dans", content.countdownLabel)
        assertEquals(listOf("Train de 18:45 · Partir dans 32 min"), content.following)
        assertNull(DepartureNotificationContent.from(state, now).countdownAt)
    }

    @Test fun leaveByCountdownSubtractsTravelAndBufferAndPairsFollowingTrains() {
        val state = board(row("missed", 300), row("cutoff", 720), row("next", 781),
            row("following", 1500), row("last", 1800))
        val content = DepartureNotificationContent.from(state, now, leaveByTravelMinutes = 10)
        assertTrue(content.leaveByCountdown)
        assertEquals("18:13", content.time)
        assertEquals(now.plusSeconds(61), content.countdownAt)
        assertEquals(2, content.countdownMinutes)
        assertEquals(1, DepartureNotificationContent.from(state, now.plusSeconds(1), 10).countdownMinutes)
        assertEquals("Train de 18:25 · Partir dans 13 min", content.following.first())
        assertTrue(content.followingTimes.first().startsWith("Train de 18:25 · Partir dans 13 min"))
        assertEquals("18:25", DepartureNotificationContent.from(state, now.plusSeconds(61), 10).time)
        val normal = DepartureNotificationContent.from(state, now)
        assertFalse(normal.leaveByCountdown)
        assertEquals("18:05", normal.time)
        assertEquals(5, normal.countdownMinutes)
    }

    @Test fun leaveByPlanningCountdownSurvivesUncertainDataWithoutClaimingLiveStatus() {
        val fresh = row("fresh", 1200)
        val cases = listOf(
            fresh.copy(recorded = now.minusSeconds(181)),
            fresh.copy(recorded = null), fresh.copy(recorded = now.plusSeconds(61)),
            fresh.copy(validUntil = now.minusSeconds(1)), fresh.copy(predicted = false))
        cases.forEach { departure ->
            val content = DepartureNotificationContent.from(board(departure,
                departure.copy(id = "following", time = now.plusSeconds(1500))), now, 10)
            assertNotNull(content.time)
            assertEquals(now.plusSeconds(480), content.countdownAt)
            assertTrue(content.countdownEstimated)
            assertEquals("Partir dans", content.countdownLabel)
            assertEquals(8, content.countdownMinutes)
            assertEquals("Train de 18:25 · Partir dans 13 min", content.following.single())
            assertNotNull(content.message)
        }
        val cancelled = row("cancelled", 1500, cancelled = true)
        val failed = DepartureNotificationContent.from(board(fresh, cancelled,
            row("later", 1800)).copy(error = "offline"), now, 10)
        assertEquals(now.plusSeconds(480), failed.countdownAt)
        assertTrue(failed.countdownEstimated)
        assertTrue(failed.followingTimes.last().contains("Partir dans"))
        assertTrue(failed.following.first().contains("Supprimé"))
        val onlyCancelled = DepartureNotificationContent.from(board(cancelled), now, 10)
        assertNull(onlyCancelled.time)
        assertFalse(onlyCancelled.following.single().contains("Partir dans"))
    }

    @Test fun noCatchableTrainKeepsMonitoringWithoutAnOverdueCountdown() {
        val content = DepartureNotificationContent.from(board(row("missed", 300), row("cutoff", 720)), now, 10)
        assertEquals("Aucun départ accessible pour le moment", content.message)
        assertNull(content.time)
        assertNull(content.countdownAt)
        assertTrue(content.following.isEmpty())
        assertEquals("Aucun départ annoncé", DepartureNotificationContent.from(board(), now, 10).message)
        assertFalse(NotificationPreferences().leaveByCountdownEnabled)
        assertTrue(NotificationPreferences(42, true).copy(enabledBootCount = null).leaveByCountdownEnabled)
    }

    @Test fun enabledSessionIsValidOnlyDuringTheBootThatStartedIt() {
        assertFalse(NotificationPreferences().isEnabled(42))
        val enabled = NotificationPreferences(enabledBootCount = 42)
        assertTrue(enabled.isEnabled(42))
        assertFalse(enabled.isEnabled(43))
        assertFalse(enabled.copy(enabledBootCount = null).isEnabled(42))
    }

    @Test fun activityAndServiceShareRequestsAndFailureCooldown() = runTest {
        var clock = now
        var attempts = 0
        val monitor = DeparturesMonitor(DeparturesRepository { attempts++; throw IOException("offline") },
            scope = backgroundScope, now = { clock })
        val screen = DeparturesViewModel(shared = monitor)
        screen.refresh()
        monitor.refresh()
        runCurrent()
        assertEquals(1, attempts)
        assertEquals(screen.state.value, monitor.state.value)
        clock = now.plusSeconds(59)
        monitor.refresh()
        screen.refresh()
        runCurrent()
        assertEquals(1, attempts)
        clock = now.plusSeconds(60)
        screen.refresh()
        monitor.refresh()
        runCurrent()
        assertEquals(2, attempts)
        assertNotNull(monitor.state.value.error)
    }
}
