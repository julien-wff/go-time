package com.julien_wff.tothehome.domain

import java.time.Instant

data class DepartureBoardState(
    val departures: List<Departure> = emptyList(),
    val refreshing: Boolean = false,
    val updatedAt: Instant? = null,
    val error: String? = null,
    val nextRefreshAt: Instant? = null,
    val journey: Journey = Journey.Default,
    val ready: Boolean = true,
)

