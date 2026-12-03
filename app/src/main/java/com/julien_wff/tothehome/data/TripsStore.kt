package com.julien_wff.tothehome.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.julien_wff.tothehome.domain.*
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

internal val ManualTripKey = stringPreferencesKey("notification_trip_id")
internal val ManualBootKey = intPreferencesKey("notification_enabled_boot")

class TripsStore(private val store: DataStore<Preferences>) {
    private val key = stringPreferencesKey("trips_v1")
    val library = store.data.onStart {
        if (store.data.first()[key] == null) edit { it }
    }.map { decode(checkNotNull(it[key])) }.distinctUntilChanged()

    suspend fun edit(transform: (TripLibrary) -> TripLibrary) {
        store.edit { values ->
            val stored = values[key]
            val before = if (stored != null) decode(stored) else {
                val route = values[stringPreferencesKey("selected_journey")]
                val routine = values[stringPreferencesKey("work_routine")]
                val manual = values[ManualBootKey] != null
                if (route == null && routine == null && !manual) TripLibrary()
                else {
                    val record = routine?.let(WorkRoutineJson::decode) ?: RoutineRecord()
                    val trip = SavedTrip("legacy-trip", route?.let(JourneyJson::decode) ?: Journey.Default,
                        routine = record.routine, handledDate = record.handledDate, outcome = record.outcome)
                    if (manual) values[ManualTripKey] = trip.id
                    TripLibrary(listOf(trip), trip.id, record.session?.copy(tripId = trip.id))
                }
            }
            val after = transform(before)
            if (stored == null || before != after) values[key] = encode(after)
            if (values[ManualTripKey]?.let { after.trip(it) == null } == true) {
                values.remove(ManualTripKey)
                values.remove(ManualBootKey)
            }
            val active = after.trip(after.session?.tripId)
            if (after.session != null && (active == null || !active.hasDetection())) {
                values[key] = encode(after.copy(session = null))
            }
        }
    }

    suspend fun select(id: String) = edit { if (it.trip(id) == null) it else it.copy(lastViewedId = id) }

    suspend fun save(trip: SavedTrip, adding: Boolean) = edit { library ->
        if (adding) {
            if (library.trip(trip.id) != null) library
            else library.copy(trips = library.trips + trip, lastViewedId = trip.id)
        } else {
            check(library.trip(trip.id) != null) { "Ce trajet a été supprimé." }
            library.updateTrip(trip.id) { saved ->
                trip.copy(handledDate = saved.handledDate, outcome = saved.outcome)
            }
        }
    }

    suspend fun delete(id: String) = edit {
        it.copy(trips = it.trips.filterNot { trip -> trip.id == id },
            lastViewedId = it.lastViewedId?.takeUnless { selected -> selected == id },
            session = it.session?.takeUnless { session -> session.tripId == id })
    }

    suspend fun startManual(bootCount: Int, id: String) {
        store.edit { values ->
            val saved = decode(checkNotNull(values[key]))
            check(saved.trip(id) != null && saved.session == null)
            values[ManualBootKey] = bootCount
            values[ManualTripKey] = id
        }
    }

    suspend fun startAutomatic(bootCount: Int, transform: (TripLibrary) -> TripLibrary) {
        store.edit { values ->
            val saved = decode(checkNotNull(values[key]))
            if (values[ManualBootKey] != bootCount && saved.session == null) {
                values[key] = encode(transform(saved))
            }
        }
    }

    val journeys: JourneyRepository = object : JourneyRepository {
        override val journey = library.map { it.lastViewed?.journey ?: Journey.Default }.distinctUntilChanged()
        override suspend fun save(journey: Journey) = edit { library ->
            library.lastViewed?.let { current -> library.updateTrip(current.id) { it.copy(journey = journey) } }
                ?: library.copy(trips = listOf(SavedTrip(java.util.UUID.randomUUID().toString(), journey)))
        }
    }

    val routines: WorkRoutineRepository = object : WorkRoutineRepository {
        override val records = library.map(TripLibrary::routineRecord).distinctUntilChanged()
        override suspend fun update(transform: (RoutineRecord) -> RoutineRecord) = edit { library ->
            val trip = library.trip(library.session?.tripId) ?: library.lastViewed ?: return@edit library
            val record = transform(library.routineRecord())
            library.updateTrip(trip.id) {
                it.copy(routine = record.routine, handledDate = record.handledDate, outcome = record.outcome)
            }.copy(session = record.session?.copy(tripId = trip.id))
        }
    }

    private fun encode(library: TripLibrary): String = JSONObject()
        .put("trips", JSONArray(library.trips.map { trip ->
            JSONObject().put("id", trip.id).put("name", trip.name)
                .put("journey", JourneyJson.encode(trip.journey))
                .put("routine", WorkRoutineJson.encode(RoutineRecord(trip.routine,
                    library.session?.takeIf { it.tripId == trip.id }, trip.handledDate, trip.outcome)))
        }))
        .put("lastViewedId", library.lastViewedId)
        .put("alarmAt", library.alarmAt?.toString())
        .toString()

    private fun decode(json: String): TripLibrary {
        val root = JSONObject(json)
        val records = root.getJSONArray("trips")
        var session: WorkSession? = null
        val trips = (0 until records.length()).map { index ->
            val entry = records.getJSONObject(index)
            val record = WorkRoutineJson.decode(entry.getString("routine"))
            val id = entry.getString("id")
            record.session?.let { session = it.copy(tripId = id) }
            SavedTrip(id, JourneyJson.decode(entry.getString("journey")), entry.getString("name"),
                record.routine, record.handledDate, record.outcome)
        }
        return TripLibrary(trips, root.optString("lastViewedId").ifEmpty { null }, session,
            root.optString("alarmAt").ifEmpty { null }?.let(Instant::parse))
    }
}

internal fun SavedTrip.hasDetection() =
    routine.enabled && routine.days.isNotEmpty() && (routine.location != null || routine.placeId != null)

private fun TripLibrary.routineRecord(): RoutineRecord {
    val trip = trip(session?.tripId) ?: lastViewed ?: return RoutineRecord()
    return RoutineRecord(trip.routine, session, trip.handledDate, trip.outcome)
}
