package com.julien_wff.gotime.data

import com.julien_wff.gotime.domain.Journey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

internal enum class QuotaApi { Departures, Navitia, Relations }

internal data class QuotaReading(
    val allowance: Long,
    val remaining: Long,
    val observedAt: Instant,
    val resetsAt: Instant,
) {
    val used get() = allowance - remaining
}

internal fun quotaReading(api: QuotaApi, status: Int, header: (String) -> String?): QuotaReading? {
    if (status !in 200..299 && status != 429) return null
    val relations = api == QuotaApi.Relations
    val suffix = if (relations) "" else "-day"
    val limit = header("X-RateLimit-Limit$suffix")?.toLongOrNull() ?: return null
    val remaining = header("X-RateLimit-Remaining$suffix")?.toLongOrNull() ?: return null
    if (limit <= 0 || remaining !in 0..limit) return null
    try {
        val observed = ZonedDateTime.parse(header("Date") ?: return null, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()
        val reset = if (relations) {
            Instant.parse(header("X-RateLimit-Reset")?.replace(' ', 'T') ?: return null)
        } else {
            // PRIM also applies a short-window limit. Use the reset only when it describes the daily quota.
            if (header("RateLimit-Limit")?.toLongOrNull() != limit ||
                header("RateLimit-Remaining")?.toLongOrNull() != remaining) return null
            val seconds = header("RateLimit-Reset")?.toLongOrNull() ?: return null
            if (seconds !in 1..86_400) return null
            observed.plusSeconds(seconds)
        }
        return QuotaReading(limit, remaining, observed, reset).takeIf { reset.isAfter(observed) }
    } catch (_: DateTimeParseException) {
        return null
    }
}

internal data class ApiUsageState(
    val readings: Map<QuotaApi, QuotaReading> = emptyMap(),
    val refreshing: Boolean = false,
    val incomplete: Boolean = false,
)

internal class ApiUsage(
    private val apiKey: String,
    private val scope: CoroutineScope,
    private val now: () -> Instant = Instant::now,
    private val probe: suspend (QuotaApi, String, String?) -> QuotaReading? = { api, url, key ->
        request(url, key, followRedirects = false) { status, connection ->
            quotaReading(api, status, connection::getHeaderField)
        }
    },
) {
    private val mutableState = MutableStateFlow(ApiUsageState())
    val state = mutableState.asStateFlow()

    suspend fun getJson(url: String, key: String?): JSONObject = requestJson(url, key) { status, header ->
        val api = when {
            url.substringBefore('?') == PrimDeparturesUrl -> QuotaApi.Departures
            url.startsWith("$PrimNavitiaUrl/") -> QuotaApi.Navitia
            url.substringBefore('?') == IdfmRelationsUrl -> QuotaApi.Relations
            else -> null
        }
        if (api != null) record(api, quotaReading(api, status, header))
    }

    fun refresh(journey: Journey?) {
        scope.launch {
            val before = mutableState.getAndUpdate {
                if (it.refreshing) it else it.copy(refreshing = true, incomplete = false)
            }
            if (before.refreshing) return@launch
            val requests = buildList {
                if (apiKey.isNotBlank()) {
                    add(Triple(QuotaApi.Departures, departuresUrl(journey ?: Journey.Default), apiKey))
                    add(Triple(QuotaApi.Navitia, "$PrimNavitiaUrl/lines?count=1", apiKey))
                }
                add(Triple(QuotaApi.Relations, "$IdfmRelationsUrl?limit=1", null))
            }
            try {
                val results = coroutineScope {
                    requests.map { (api, url, key) ->
                        async {
                            val reading = try { probe(api, url, key) } catch (_: IOException) { null }
                            record(api, reading)
                        }
                    }.awaitAll()
                }
                mutableState.update { it.copy(incomplete = results.any { !it }) }
            } finally {
                mutableState.update { it.copy(refreshing = false) }
            }
        }
    }

    private fun record(api: QuotaApi, reading: QuotaReading?): Boolean {
        if (reading == null || !reading.resetsAt.isAfter(now())) return false
        mutableState.update { state ->
            val prior = state.readings[api]
            if (prior != null && (prior.observedAt > reading.observedAt ||
                    prior.observedAt == reading.observedAt && prior.resetsAt == reading.resetsAt &&
                    prior.allowance == reading.allowance && prior.remaining < reading.remaining)) state
            else state.copy(readings = state.readings + (api to reading))
        }
        return true
    }
}
