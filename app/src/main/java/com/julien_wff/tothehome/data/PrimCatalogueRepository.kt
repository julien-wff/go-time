package com.julien_wff.tothehome.data

import com.julien_wff.tothehome.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class PrimCatalogueRepository(
    private val apiKey: String,
    private val get: suspend (String, String?) -> JSONObject = ::requestJson,
) : TransitCatalogueRepository {
    private val base = "https://prim.iledefrance-mobilites.fr/marketplace/v2/navitia"
    private var lineCache: List<TransitLine>? = null
    private val stopCache = mutableMapOf<String, List<TransitStop>>()
    private val directionCache = mutableMapOf<String, List<TransitDirection>>()
    private val identityCache = mutableMapOf<String, String>()

    override suspend fun lines(): List<TransitLine> = withContext(Dispatchers.IO) {
        lineCache ?: CatalogueParser.lines(pages("lines", "lines", 1)).also { lineCache = it }
    }

    override suspend fun stops(line: TransitLine): List<TransitStop> = withContext(Dispatchers.IO) {
        stopCache[line.id] ?: CatalogueParser.stops(
            pages("lines/${encoded(line.id)}/stop_areas", "stop_areas", 1)
        ).also { stopCache[line.id] = it }
    }

    override suspend fun directions(line: TransitLine): List<TransitDirection> = withContext(Dispatchers.IO) {
        directionCache[line.id] ?: CatalogueParser.directions(
            pages("lines/${encoded(line.id)}/routes", "routes", 2)
        ).also { directionCache[line.id] = it }
    }

    override suspend fun canonicalStopAreaId(reference: String): String = withContext(Dispatchers.IO) {
        identityCache[reference] ?: run {
            val match = Regex("^STIF:(StopArea:SP|StopPoint:Q):([0-9]+):$").matchEntire(reference)
                ?: throw IOException("Le terminus ou l'arrêt enregistré n'est pas reconnu.")
            val id = match.groupValues[2]
            val filter = if (match.groupValues[1] == "StopPoint:Q") "arrid='$id'" else "zdaid='$id' or zdcid='$id'"
            val url = "https://data.iledefrance-mobilites.fr/api/explore/v2.1/catalog/datasets/relations/records" +
                "?select=zdcid&where=${encoded(filter)}&group_by=zdcid&limit=2"
            val records = get(url, null).getJSONArray("results")
            if (records.length() != 1) throw IOException("Le terminus ou l'arrêt enregistré n'est pas reconnu.")
            val zdc = records.getJSONObject(0).getString("zdcid")
            if (!zdc.matches(Regex("[0-9]+"))) throw IOException("Le terminus ou l'arrêt enregistré n'est pas reconnu.")
            "stop_area:IDFM:$zdc".also { identityCache[reference] = it }
        }
    }

    override suspend fun resolveDirection(direction: TransitDirection): TransitDirection = withContext(Dispatchers.IO) {
        // The original fixed journey already has a known, working SIRI reference.
        if (direction.id.isBlank()) return@withContext direction
        val zdc = CatalogueParser.stopId(direction.id)
            ?: throw IOException("Le terminus choisi n'est pas reconnu. Choisissez une autre direction.")
        val references = direction.references.toMutableSet()
        var offset = 0
        do {
            val url = "https://data.iledefrance-mobilites.fr/api/explore/v2.1/catalog/datasets/relations/records" +
                "?select=zdcid,zdaid,arrid&where=${encoded("zdcid='$zdc'")}&limit=100&offset=$offset"
            val response = get(url, null)
            val records = response.getJSONArray("results")
            references += CatalogueParser.destinationReferences(records, zdc)
            offset += records.length()
        } while (records.length() > 0 && offset < response.getInt("total_count"))
        direction.copy(references = references)
    }

    private suspend fun pages(path: String, field: String, depth: Int): JSONArray {
        val all = JSONArray()
        var page = 0
        do {
            val response = get("$base/$path?count=1000&start_page=$page&depth=$depth" +
                "&disable_geojson=true&disable_disruption=true", apiKey)
            val items = response.getJSONArray(field)
            for (i in 0 until items.length()) all.put(items.getJSONObject(i))
            val total = response.optJSONObject("pagination")?.optInt("total_result", all.length()) ?: all.length()
            page++
        } while (items.length() > 0 && all.length() < total)
        return all
    }
}

internal object CatalogueParser {
    private val linePattern = Regex("^line:IDFM:(C[0-9]+)$")
    private val stopPattern = Regex("^stop_area:IDFM:([0-9]+)$")
    fun stopId(id: String): String? = stopPattern.matchEntire(id)?.groupValues?.get(1)

    fun lines(items: JSONArray): List<TransitLine> = (0 until items.length()).mapNotNull { index ->
        val line = items.getJSONObject(index)
        val id = line.getString("id")
        val code = linePattern.matchEntire(id)?.groupValues?.get(1) ?: return@mapNotNull null
        val modes = line.optJSONArray("physical_modes")
        val rail = (0 until (modes?.length() ?: 0)).any {
            modes!!.getJSONObject(it).optString("id") in setOf("physical_mode:Train", "physical_mode:RapidTransit")
        }
        TransitLine(id, "STIF:Line::$code:", line.optString("code").ifBlank { line.getString("name") },
            line.getString("name"), line.optJSONObject("commercial_mode")?.optString("name").orEmpty(),
            line.optJSONObject("network")?.optString("name").orEmpty(),
            line.optString("color"), line.optString("text_color"), rail)
    }.distinctBy { it.id }.sortedWith(compareBy({ it.mode }, { it.code }, { it.network }))

    fun stops(items: JSONArray): List<TransitStop> = (0 until items.length()).mapNotNull { index ->
        val stop = items.getJSONObject(index)
        val id = stop.getString("id")
        val zdc = stopId(id) ?: return@mapNotNull null
        TransitStop(id, stop.optString("label").ifBlank { stop.getString("name") }, "STIF:StopArea:SP:$zdc:")
    }.distinctBy { it.id }.sortedBy { it.name }

    fun directions(items: JSONArray): List<TransitDirection> = (0 until items.length()).mapNotNull { index ->
        val direction = items.getJSONObject(index).optJSONObject("direction") ?: return@mapNotNull null
        val id = direction.optString("id")
        val zdc = stopId(id) ?: return@mapNotNull null
        val name = direction.optJSONObject("stop_area")?.optString("name").orEmpty()
            .ifBlank { direction.optString("name") }
        if (name.isBlank()) return@mapNotNull null
        TransitDirection(id, name, setOf("STIF:StopArea:SP:$zdc:"))
    }.distinctBy { it.id }.sortedBy { it.name }

    fun destinationReferences(records: JSONArray, zdc: String): Set<String> = buildSet {
        add("STIF:StopArea:SP:$zdc:")
        for (i in 0 until records.length()) {
            val record = records.getJSONObject(i)
            if (record.optString("zdcid") != zdc) continue
            record.optString("zdaid").takeIf { it.matches(Regex("[0-9]+")) }
                ?.let { add("STIF:StopArea:SP:$it:") }
            record.optString("arrid").takeIf { it.matches(Regex("[0-9]+")) }
                ?.let { add("STIF:StopPoint:Q:$it:") }
        }
    }
}
