package com.julien_wff.tothehome.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

val WorkZone: ZoneId = ZoneId.of("Europe/Paris")
val WorkRadii = listOf(25, 50, 75, 100, 150, 200, 500)
val Weekdays = DayOfWeek.entries.take(5).toSet()

data class WorkLocation(
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int = 150,
    val placeId: String? = null,
    val fetchedAt: Instant? = null,
) {
    init {
        require(latitude.isFinite() && latitude in -90.0..90.0)
        require(longitude.isFinite() && longitude in -180.0..180.0)
        require(radiusMeters in 25..500)
    }

    fun needsRefresh(now: Instant): Boolean = placeId != null &&
        (fetchedAt == null || !fetchedAt.plusSeconds(29 * 86400L).isAfter(now))

    fun expired(now: Instant): Boolean = placeId != null &&
        (fetchedAt == null || !fetchedAt.plusSeconds(30 * 86400L).isAfter(now))
}

data class WorkRoutine(
    val enabled: Boolean = false,
    val location: WorkLocation? = null,
    val checkTime: LocalTime = LocalTime.of(17, 0),
    val travelMinutes: Int = 10,
    val placeId: String? = location?.placeId,
    val radiusMeters: Int = location?.radiusMeters ?: 150,
    val days: Set<DayOfWeek> = Weekdays,
) {
    init { require(travelMinutes in 1..120 && radiusMeters in 25..500) }
}

fun nextWorkCheck(time: LocalTime, now: Instant, handledDate: LocalDate? = null,
    days: Set<DayOfWeek> = Weekdays): Instant {
    require(days.isNotEmpty())
    var day = now.atZone(WorkZone).toLocalDate()
    while (true) {
        val candidate = day.atTime(time).atZone(WorkZone).toInstant()
        if (day.dayOfWeek in days &&
            day != handledDate && candidate.isAfter(now)) return candidate
        day = day.plusDays(1)
    }
}

enum class WorkPhase { Checking, AtWork, Walking }

data class WorkSession(
    val location: WorkLocation,
    val travelMinutes: Int,
    val phase: WorkPhase = WorkPhase.Checking,
    val exitAt: Instant? = null,
    val deadline: Instant? = null,
    val deadlineElapsed: Long? = null,
    val bootCount: Int,
    val id: String = java.util.UUID.randomUUID().toString(),
    val tripId: String? = null,
) {
    init {
        require(travelMinutes in 1..120)
        require(phase != WorkPhase.Walking || (exitAt != null && deadline != null && !deadline.isBefore(exitAt)))
    }
    fun remainingMillis(now: Instant, elapsed: Long, currentBoot: Int): Long? = deadline?.let {
        if (currentBoot == bootCount && deadlineElapsed != null) deadlineElapsed - elapsed
        else it.toEpochMilli() - now.toEpochMilli()
    }
}

data class RoutineRecord(
    val routine: WorkRoutine = WorkRoutine(),
    val session: WorkSession? = null,
    val handledDate: LocalDate? = null,
    val outcome: String? = null,
)

interface WorkRoutineRepository {
    val records: Flow<RoutineRecord>
    suspend fun update(transform: (RoutineRecord) -> RoutineRecord)
}

enum class WorkPresence { Inside, Outside, Uncertain }

fun workPresence(distanceMeters: Float, accuracyMeters: Float, radiusMeters: Int): WorkPresence {
    if (!distanceMeters.isFinite() || !accuracyMeters.isFinite() || accuracyMeters < 0 ||
        accuracyMeters > radiusMeters / 2f) return WorkPresence.Uncertain
    return when {
        distanceMeters <= radiusMeters -> WorkPresence.Inside
        distanceMeters - accuracyMeters > radiusMeters + 50 -> WorkPresence.Outside
        else -> WorkPresence.Uncertain
    }
}

/** A single noisy fix must not start the walk timer. */
class WorkExitConfirmation {
    private var outsideAt: Instant? = null

    fun accept(presence: WorkPresence, time: Instant): Instant? {
        if (presence != WorkPresence.Outside) {
            outsideAt = null
            return null
        }
        val first = outsideAt
        if (first == null || time.isBefore(first) || time.isAfter(first.plusSeconds(90))) {
            outsideAt = time
            return null
        }
        return first.takeIf { !time.isBefore(it.plusSeconds(15)) }
    }
}
