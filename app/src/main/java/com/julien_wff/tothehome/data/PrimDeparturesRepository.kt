package com.julien_wff.tothehome.data

import com.julien_wff.tothehome.domain.Departure
import com.julien_wff.tothehome.domain.DeparturesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.time.Duration
import java.time.Instant

class PrimDeparturesRepository(private val apiKey: String) : DeparturesRepository {
    override suspend fun fetch(): List<Departure> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) throw IOException("Accès aux horaires non configuré. Ajoutez le jeton PRIM puis reconstruisez l’application.")
        val connection = URL("https://prim.iledefrance-mobilites.fr/marketplace/stop-monitoring" +
            "?MonitoringRef=STIF%3AStopArea%3ASP%3A43069%3A&LineRef=STIF%3ALine%3A%3AC01739%3A")
            .openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("apikey", apiKey)
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Cache-Control", "no-cache")
            when (connection.responseCode) {
                200 -> connection.inputStream.bufferedReader().use { PrimParser.parse(it.readText(), Instant.now()) }
                401, 403 -> throw IOException("Accès aux horaires refusé. Vérifiez le jeton PRIM et ses autorisations.")
                429 -> throw IOException("Limite de consultation atteinte. Réessayez plus tard.")
                else -> throw IOException("Le service des horaires est indisponible. Réessayez dans un instant.")
            }
        } finally {
            connection.disconnect()
        }
    }
}

object PrimParser {
    private fun value(field: Any?): String = when (field) {
        null, JSONObject.NULL -> ""
        is JSONObject -> value(field.opt("value"))
        is JSONArray -> (0 until field.length()).firstNotNullOfOrNull { value(field.opt(it)).ifBlank { null } } ?: ""
        else -> field.toString()
    }
    private fun instant(field: Any?): Instant? = runCatching { Instant.parse(value(field)) }.getOrNull()
    private fun normalized(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKD)
        .filter { it.isLetterOrDigit() }.lowercase(java.util.Locale.ROOT)

    fun parse(json: String, now: Instant): List<Departure> {
        val service = JSONObject(json).optJSONObject("Siri")?.optJSONObject("ServiceDelivery")
            ?: throw IOException("Réponse des horaires illisible. Réessayez dans un instant.")
        val deliveries = service.optJSONArray("StopMonitoringDelivery")
            ?: throw IOException("Réponse des horaires incomplète. Réessayez dans un instant.")
        fun checkStatus(item: JSONObject) {
            if (item.opt("Status") == false || (item.has("ErrorCondition") && !item.isNull("ErrorCondition"))) {
                throw IOException("Le service ne peut pas fournir les départs pour le moment.")
            }
        }
        checkStatus(service)
        val rows = mutableMapOf<String, Departure>()
        for (i in 0 until deliveries.length()) {
            val delivery = deliveries.getJSONObject(i)
            checkStatus(delivery)
            val visits = delivery.optJSONArray("MonitoredStopVisit") ?: continue
            for (j in 0 until visits.length()) {
                val visit = visits.optJSONObject(j) ?: continue
                val journey = visit.optJSONObject("MonitoredVehicleJourney") ?: continue
                val call = journey.optJSONObject("MonitoredCall") ?: continue
                if (value(journey.opt("LineRef")) != "STIF:Line::C01739:") continue
                val destination = value(journey.opt("DestinationName")).ifBlank { value(call.opt("DestinationDisplay")) }
                if (value(journey.opt("DestinationRef")) != "STIF:StopArea:SP:47898:" && normalized(destination) != "ermonteaubonne") continue
                val aimed = instant(call.opt("AimedDepartureTime"))
                val expected = instant(call.opt("ExpectedDepartureTime"))
                val status = value(call.opt("DepartureStatus"))
                val monitored = journey.opt("Monitored") != false
                val time = (if (status == "cancelled" || !monitored) aimed ?: expected else expected ?: aimed) ?: continue
                val train = value(journey.optJSONObject("TrainNumbers")?.opt("TrainNumberRef"))
                    .ifBlank { value(journey.opt("VehicleJourneyName")) }
                val id = value(journey.optJSONObject("FramedVehicleJourneyRef")?.opt("DatedVehicleJourneyRef"))
                    .ifBlank { "$train|${aimed ?: time}" }
                val row = Departure(id, time, aimed, instant(visit.opt("RecordedAtTime")),
                    instant(delivery.opt("ValidUntilTime")), train, value(journey.opt("JourneyNote")),
                    value(call.opt("DeparturePlatformName")), status, monitored && expected != null,
                    if (aimed != null && expected != null && monitored && status != "cancelled")
                        Duration.between(aimed, expected).seconds else null, call.opt("VehicleAtStop") == true)
                val previous = rows[id]
                if (previous == null || (row.recorded ?: Instant.MIN) > (previous.recorded ?: Instant.MIN)) rows[id] = row
            }
        }
        return rows.values.filter { !it.time.isBefore(now) && it.status !in setOf("departed", "missed", "notExpected") }
            .sortedBy { it.time }.take(5)
    }
}
