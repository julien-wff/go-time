package com.julien_wff.tothehome

import com.julien_wff.tothehome.domain.*
import com.julien_wff.tothehome.notifications.nextNotificationChange
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class WorkRoutineTest {
    @Test fun eachScheduleUsesItsOwnSelectedDays() {
        val friday = Instant.parse("2026-11-27T18:00:00Z")
        val saturday = java.time.DayOfWeek.SATURDAY
        val sunday = java.time.DayOfWeek.SUNDAY
        assertEquals(Instant.parse("2026-11-28T08:30:00Z"),
            nextWorkCheck(LocalTime.of(9, 30), friday, days = setOf(saturday)))
        assertEquals(Instant.parse("2026-11-29T15:00:00Z"),
            nextWorkCheck(LocalTime.of(16, 0), friday, days = setOf(sunday)))
    }
    private val now = Instant.parse("2026-11-20T16:00:00Z") // Friday, 17:00 in Paris.
    private val work = WorkLocation(48.9, 2.3)

    @Test fun weekdayCheckSkipsWeekendsAndAnAlreadyHandledDate() {
        assertEquals(Instant.parse("2026-11-23T16:00:00Z"), nextWorkCheck(LocalTime.of(17, 0), now))
        assertEquals(Instant.parse("2026-11-23T16:00:00Z"),
            nextWorkCheck(LocalTime.of(17, 0), now.minusSeconds(60), LocalDate.parse("2026-11-20")))
        assertEquals(now, nextWorkCheck(LocalTime.of(17, 0), now.minusSeconds(1)))
    }

    @Test fun parisWallTimeSurvivesDaylightSavingChanges() {
        assertEquals(Instant.parse("2026-03-30T15:00:00Z"), nextWorkCheck(LocalTime.of(17, 0), Instant.parse("2026-03-27T17:00:00Z")))
        assertEquals(Instant.parse("2026-10-26T16:00:00Z"), nextWorkCheck(LocalTime.of(17, 0), Instant.parse("2026-10-23T16:00:00Z")))
    }

    @Test fun uncertainFixesAndBoundaryJitterDoNotCountAsExit() {
        assertEquals(WorkPresence.Inside, workPresence(120f, 20f, 150))
        assertEquals(WorkPresence.Uncertain, workPresence(210f, 30f, 150))
        assertEquals(WorkPresence.Outside, workPresence(250f, 30f, 150))
        assertEquals(WorkPresence.Uncertain, workPresence(500f, 100f, 150))
        assertEquals(WorkPresence.Uncertain, workPresence(Float.NaN, 10f, 150))
        val exit = WorkExitConfirmation()
        assertNull(exit.accept(WorkPresence.Outside, now))
        assertNull(exit.accept(WorkPresence.Outside, now.plusSeconds(14)))
        assertEquals(now, exit.accept(WorkPresence.Outside, now.plusSeconds(15)))
        exit.accept(WorkPresence.Inside, now.plusSeconds(16))
        assertNull(exit.accept(WorkPresence.Outside, now.plusSeconds(17)))
        exit.accept(WorkPresence.Uncertain, now.plusSeconds(18))
        assertNull(exit.accept(WorkPresence.Outside, now.plusSeconds(40)))
        assertNull(exit.accept(WorkPresence.Outside, now.plusSeconds(200)))
    }

    @Test fun walkingDeadlineUsesElapsedTimeUntilRebootAndReturningCancelsIt() {
        val walking = WorkSession(work, 10, WorkPhase.Walking, now, now.plusSeconds(600), 610_000, 4)
        assertEquals(600_000L, walking.remainingMillis(now.plusSeconds(3600), 10_000, 4))
        assertEquals(590_000L, walking.remainingMillis(now.plusSeconds(10), 100, 5))
        assertTrue(walking.remainingMillis(now, 610_001, 4)!! < 0)
        val returned = walking.copy(phase = WorkPhase.AtWork, deadline = null, deadlineElapsed = null, exitAt = null)
        assertNull(returned.remainingMillis(now, 10_000, 4))
    }

    @Test fun smallWorkAreasRequireAnAccurateFixAndStillRejectBoundaryJitter() {
        assertEquals(25, work.copy(radiusMeters = 25).radiusMeters)
        assertEquals(WorkPresence.Inside, workPresence(20f, 10f, 25))
        assertEquals(WorkPresence.Uncertain, workPresence(20f, 20f, 25))
        assertEquals(WorkPresence.Uncertain, workPresence(80f, 10f, 25))
        assertEquals(WorkPresence.Outside, workPresence(90f, 10f, 25))
    }

    @Test fun onlyGoogleDerivedCoordinatesNeedPeriodicRefresh() {
        assertFalse(work.expired(now.plusSeconds(100 * 86400L)))
        val google = work.copy(placeId = "a-place", fetchedAt = now)
        assertFalse(google.needsRefresh(now.plusSeconds(28 * 86400L)))
        assertTrue(google.needsRefresh(now.plusSeconds(29 * 86400L)))
        assertFalse(google.expired(now.plusSeconds(29 * 86400L)))
        assertTrue(google.expired(now.plusSeconds(30 * 86400L)))
        assertTrue(google.copy(fetchedAt = null).expired(now))
    }

    @Test fun notificationSleepsUntilTheNextRealBoundary() {
        val row = Departure("one", now.plusSeconds(130), null, now, now.plusSeconds(300), "", "", "", "onTime", true, 0, false)
        val board = DepartureBoardState(listOf(row), updatedAt = now, nextRefreshAt = now.plusSeconds(60))
        assertEquals(now.plusSeconds(10), nextNotificationChange(board, now))
        assertEquals(now.plusSeconds(60), nextNotificationChange(board, now.plusSeconds(10)))
        assertEquals(now.plusMillis(1), nextNotificationChange(board.copy(departures = listOf(row.copy(validUntil = now))), now))
    }

    @Test fun leaveByUpdateWakesAtMinuteAndCutoffBoundaries() {
        val row = Departure("one", now.plusSeconds(790), null, now, now.plusSeconds(300), "", "", "", "onTime", true, 0, false)
        val board = DepartureBoardState(listOf(row), updatedAt = now)
        assertEquals(now.plusSeconds(10), nextNotificationChange(board, now, 10))
        assertEquals(now.plusSeconds(70), nextNotificationChange(board, now.plusSeconds(10), 10))
        assertEquals(now.plusMillis(1), nextNotificationChange(board.copy(departures = listOf(row.copy(validUntil = now))), now, 10))
    }
}
