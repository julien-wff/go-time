package com.julien_wff.tothehome.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.julien_wff.tothehome.domain.*
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

val Context.journeyDataStore by preferencesDataStore(name = "journey")

class JourneyPreferences(private val store: DataStore<Preferences>) : JourneyRepository {
    private val selectedJourney = stringPreferencesKey("selected_journey")

    override val journey = store.data.map { preferences ->
        preferences[selectedJourney]?.let(JourneyJson::decode) ?: Journey.Default
    }

    override suspend fun save(journey: Journey) {
        val json = JourneyJson.encode(journey)
        store.edit { it[selectedJourney] = json }
    }
}

internal object JourneyJson {
    fun encode(journey: Journey): String = with(journey) {
        JSONObject().put("line", JSONObject()
            .put("id", line.id).put("reference", line.reference).put("code", line.code)
            .put("name", line.name).put("mode", line.mode).put("network", line.network)
            .put("color", line.color).put("textColor", line.textColor).put("rail", line.rail))
            .put("stop", JSONObject().put("id", stop.id).put("name", stop.name).put("monitoringRef", stop.monitoringRef))
            .put("direction", JSONObject().put("id", direction.id).put("name", direction.name)
                .put("references", JSONArray(direction.references.sorted())))
            .toString()
    }

    fun decode(json: String): Journey = try {
        val root = JSONObject(json)
        val line = root.getJSONObject("line")
        val stop = root.getJSONObject("stop")
        val direction = root.getJSONObject("direction")
        val refs = direction.getJSONArray("references")
        Journey(
            TransitLine(line.getString("id"), line.getString("reference"), line.getString("code"),
                line.getString("name"), line.getString("mode"), line.optString("network"),
                line.optString("color"), line.optString("textColor"), line.optBoolean("rail")),
            TransitStop(stop.getString("id"), stop.getString("name"), stop.getString("monitoringRef")),
            TransitDirection(direction.getString("id"), direction.getString("name"),
                (0 until refs.length()).map { refs.getString(it) }.filter { it.isNotBlank() }.toSet()),
        )
    } catch (error: Exception) {
        throw IOException("Impossible de lire le trajet enregistré. Réessayez avant de modifier vos paramètres.", error)
    }
}
