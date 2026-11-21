package com.julien_wff.tothehome.domain

import java.time.Duration
import java.time.Instant

data class Departure(
    val id: String,
    val time: Instant,
    val scheduled: Instant?,
    val recorded: Instant?,
    val validUntil: Instant?,
    val train: String,
    val mission: String,
    val platform: String,
    val status: String,
    val predicted: Boolean,
    val delaySeconds: Long?,
    val atPlatform: Boolean,
) {
    val cancelled get() = status == "cancelled"
    fun isFresh(now: Instant): Boolean = recorded != null &&
        Duration.between(recorded, now).seconds in -60..180 &&
        (validUntil == null || !validUntil.isBefore(now))
}

fun interface DeparturesRepository {
    suspend fun fetch(journey: Journey): List<Departure>
}
