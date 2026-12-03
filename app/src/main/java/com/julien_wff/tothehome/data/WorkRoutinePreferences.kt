package com.julien_wff.tothehome.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.julien_wff.tothehome.domain.*
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.DayOfWeek
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import org.json.JSONArray

class WorkRoutinePreferences(private val store: DataStore<Preferences>) : WorkRoutineRepository {
    private val key = stringPreferencesKey("work_routine")
    override val records = store.data.map { values ->
        values[key]?.let(WorkRoutineJson::decode) ?: RoutineRecord()
    }

    override suspend fun update(transform: (RoutineRecord) -> RoutineRecord) {
        store.edit { values ->
            val before = values[key]?.let(WorkRoutineJson::decode) ?: RoutineRecord()
            values[key] = WorkRoutineJson.encode(transform(before))
        }
    }
}

internal object WorkRoutineJson {
    private fun WorkLocation.json() = JSONObject().put("latitude", latitude).put("longitude", longitude)
        .put("radius", radiusMeters).put("placeId", placeId).put("fetchedAt", fetchedAt?.toString())

    private fun JSONObject.location() = WorkLocation(getDouble("latitude"), getDouble("longitude"),
        getInt("radius"), nullable("placeId"), nullable("fetchedAt")?.let(Instant::parse))

    private fun JSONObject.nullable(key: String): String? = if (isNull(key)) null else getString(key)

    fun encode(record: RoutineRecord): String = with(record) {
        JSONObject().put("enabled", routine.enabled).put("location", routine.location?.json())
            .put("placeId", routine.placeId).put("radius", routine.radiusMeters)
            .put("time", routine.checkTime.toString()).put("travel", routine.travelMinutes)
            .put("days", JSONArray(routine.days.sorted().map { it.name }))
            .put("handled", handledDate?.toString()).put("outcome", outcome)
            .put("session", session?.let {
                JSONObject().put("location", it.location.json()).put("travel", it.travelMinutes)
                    .put("phase", it.phase.name).put("exit", it.exitAt?.toString())
                    .put("deadline", it.deadline?.toString()).put("elapsed", it.deadlineElapsed)
                    .put("boot", it.bootCount).put("id", it.id).put("tripId", it.tripId)
            }).toString()
    }

    fun decode(json: String): RoutineRecord = try {
        val root = JSONObject(json)
        RoutineRecord(
            WorkRoutine(root.getBoolean("enabled"), root.optJSONObject("location")?.location(),
                LocalTime.parse(root.getString("time")), root.getInt("travel"),
                root.nullable("placeId"), root.getInt("radius"),
                root.optJSONArray("days")?.let { days ->
                    (0 until days.length()).map { DayOfWeek.valueOf(days.getString(it)) }.toSet()
                } ?: Weekdays),
            root.optJSONObject("session")?.let {
                WorkSession(it.getJSONObject("location").location(), it.getInt("travel"),
                    WorkPhase.valueOf(it.getString("phase")), it.nullable("exit")?.let(Instant::parse),
                    it.nullable("deadline")?.let(Instant::parse),
                    if (it.isNull("elapsed")) null else it.getLong("elapsed"), it.getInt("boot"), it.getString("id"),
                    it.nullable("tripId"))
            }, root.nullable("handled")?.let(LocalDate::parse), root.nullable("outcome"),
        )
    } catch (error: Exception) {
        throw IOException("Impossible de lire le départ automatique. Réessayez.", error)
    }
}
