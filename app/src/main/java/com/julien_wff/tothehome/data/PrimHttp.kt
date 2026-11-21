package com.julien_wff.tothehome.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal fun encoded(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

internal suspend fun requestJson(url: String, apiKey: String? = null): JSONObject = withContext(Dispatchers.IO) {
    if (apiKey != null && apiKey.isBlank()) {
        throw IOException("Accès PRIM non configuré. Ajoutez le jeton puis reconstruisez l'application.")
    }
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        if (apiKey != null) connection.setRequestProperty("apikey", apiKey)
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-cache")
        when (connection.responseCode) {
            200 -> connection.inputStream.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
            401, 403 -> throw IOException("Accès PRIM refusé. Vérifiez les autorisations du jeton, dont l'accès au calculateur Navitia pour la recherche.")
            429 -> throw IOException("Limite de consultation atteinte. Réessayez plus tard.")
            else -> throw IOException("Le service est indisponible. Vérifiez votre connexion et réessayez.")
        }
    } finally {
        connection.disconnect()
    }
}
