package com.julien_wff.tothehome.domain

import java.time.Instant
import java.time.LocalDate

data class SavedTrip(
    val id: String,
    val journey: Journey,
    val name: String = "",
    val routine: WorkRoutine = WorkRoutine(),
    val handledDate: LocalDate? = null,
    val outcome: String? = null,
) {
    val title get() = name.ifBlank { journey.stop.stationName }
    val route get() = "${journey.stop.stationName} → ${journey.direction.name}"
}

data class TripLibrary(
    val trips: List<SavedTrip> = emptyList(),
    val lastViewedId: String? = null,
    val session: WorkSession? = null,
    val alarmAt: Instant? = null,
) {
    fun trip(id: String?) = trips.firstOrNull { it.id == id }
    val lastViewed get() = trip(lastViewedId) ?: trips.firstOrNull()
    fun updateTrip(id: String, update: (SavedTrip) -> SavedTrip) =
        copy(trips = trips.map { if (it.id == id) update(it) else it })
}
