package com.julien_wff.gotime.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import com.julien_wff.gotime.domain.Journey

internal const val PrimDeparturesUrl = "https://prim.iledefrance-mobilites.fr/marketplace/stop-monitoring"
internal const val PrimNavitiaUrl = "https://prim.iledefrance-mobilites.fr/marketplace/v2/navitia"
internal const val IdfmRelationsUrl = "https://data.iledefrance-mobilites.fr/api/explore/v2.1/catalog/datasets/relations/records"

internal fun encoded(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

internal fun departuresUrl(journey: Journey) = "$PrimDeparturesUrl" +
    "?MonitoringRef=${encoded(journey.stop.monitoringRef)}&LineRef=${encoded(journey.line.reference)}"

internal suspend fun requestJson(
    url: String,
    apiKey: String? = null,
    onHeaders: (Int, (String) -> String?) -> Unit = { _, _ -> },
): JSONObject = request(url, apiKey) { status, connection ->
    onHeaders(status, connection::getHeaderField)
    when (status) {
        200 -> connection.inputStream.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        401, 403 -> throw IOException("Accès PRIM refusé. Vérifiez les autorisations du jeton, dont l'accès au calculateur Navitia pour la recherche.")
        429 -> throw IOException("Limite de consultation atteinte. Réessayez plus tard.")
        else -> throw IOException("Le service est indisponible. Vérifiez votre connexion et réessayez.")
    }
}

internal suspend fun <T> request(
    url: String,
    apiKey: String?,
    followRedirects: Boolean = true,
    read: (Int, HttpURLConnection) -> T,
): T = withContext(Dispatchers.IO) {
    if (apiKey != null && apiKey.isBlank()) {
        throw IOException("Accès PRIM non configuré. Ajoutez le jeton puis reconstruisez l'application.")
    }
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = followRedirects
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        if (apiKey != null) connection.setRequestProperty("apikey", apiKey)
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-cache")
        read(connection.responseCode, connection)
    } finally {
        connection.disconnect()
    }
}
