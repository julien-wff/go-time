package com.julien_wff.gotime

import com.julien_wff.gotime.domain.*
import com.julien_wff.gotime.notifications.nextNotificationChange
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

    @Test fun sustainedIndoorMotionStillAllowsAZoneExitCheckAtTheBoundary() {
        val checks = WorkExitChecks(radiusMeters = 150)
        val exit = WorkExitConfirmation()
        for (elapsed in 0L until 600_000L step 30_000L) {
            checks.recordLocation(elapsed, insideDistanceWithAccuracy = 100f)
            checks.recordMotion(elapsed)
            assertNull(checks.startCheck(elapsed, outside = false))
            assertNull(exit.accept(WorkPresence.Inside, now.plusMillis(elapsed)))
        }
        checks.recordLocation(600_000L, insideDistanceWithAccuracy = 140f)
        assertEquals(WorkAccuracyCheck.Motion, checks.startCheck(600_000L, outside = false))
        val firstOutside = now.plusSeconds(603)
        assertNull(exit.accept(workPresence(230f, 20f, 150), firstOutside))
        assertEquals(firstOutside, exit.accept(workPresence(250f, 20f, 150), firstOutside.plusSeconds(15)))
    }

    @Test fun motionCanCheckAStaleFixAndCanRetryAtTheNextCooldown() {
        val checks = WorkExitChecks(radiusMeters = 150)
        checks.recordLocation(0L, insideDistanceWithAccuracy = 100f)
        checks.recordMotion(44_999L)
        assertNull(checks.startCheck(44_999L, outside = false))
        assertEquals(WorkAccuracyCheck.Motion, checks.startCheck(45_000L, outside = false))
        assertNull(checks.startCheck(45_000L, outside = true))
        checks.recordMotion(130_000L)
        assertNull(checks.startCheck(134_999L, outside = false))
        assertEquals(WorkAccuracyCheck.Motion, checks.startCheck(135_000L, outside = false))
        checks.clearMotion()
        assertNull(checks.startCheck(225_000L, outside = false))
        assertEquals(WorkAccuracyCheck.Outside, checks.startCheck(255_000L, outside = true))
    }

    @Test fun oldOrUnavailableMotionLeavesTheLocationOnlyCooldownInPlace() {
        val checks = WorkExitChecks(radiusMeters = 25)
        checks.recordMotion(0L)
        assertNull(checks.startCheck(90_001L, outside = false))
        assertEquals(WorkAccuracyCheck.Outside, checks.startCheck(90_001L, outside = true))
        assertNull(checks.startCheck(210_000L, outside = true))
        assertEquals(WorkAccuracyCheck.Outside, checks.startCheck(210_001L, outside = true))
        checks.recordMotion(330_001L)
        checks.recordLocation(330_001L, insideDistanceWithAccuracy = 18f)
        assertNull(checks.startCheck(330_001L, outside = false))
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
