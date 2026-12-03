package com.julien_wff.tothehome.notifications

import com.julien_wff.tothehome.domain.Departure
import com.julien_wff.tothehome.domain.DepartureBoardState
import com.julien_wff.tothehome.domain.badgeColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

private val notificationClock = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)
    .withZone(ZoneId.of("Europe/Paris"))

data class DepartureNotificationContent(
    val line: String,
    val lineColor: String,
    val lineTextColor: String,
    val station: String,
    val direction: String,
    val time: String?,
    val platform: String?,
    val status: String?,
    val countdownAt: Instant?,
    val following: List<String>,
    val followingTimes: List<String>,
    val message: String?,
    val countdownMinutes: Int? = null,
    val leaveByCountdown: Boolean = false,
    val countdownEstimated: Boolean = false,
    val pillCountdownMinutes: Int? = countdownMinutes,
) {
    val countdownLabel get() = if (leaveByCountdown) "Partir dans" else "Dans"
    val route get() = station + " → " + direction
    val title get() = if (time != null) line + " · Départ à " + time else line + " · Prochains départs"
    val summary get() = listOfNotNull(platform, status, message).joinToString(" · ")

    companion object {
        fun from(state: DepartureBoardState, now: Instant,
            leaveByTravelMinutes: Int? = null): DepartureNotificationContent {
            val upcoming = state.departures.filter { it.time.isAfter(now) }
            val rows = upcoming.filter { notificationCountdownTime(it.time, leaveByTravelMinutes).isAfter(now) }
            val next = rows.firstOrNull { !it.cancelled }
            val failed = state.error != null || !state.ready
            val live = next != null && !failed && next.predicted && next.isFresh(now)
            val leaveBy = leaveByTravelMinutes != null
            val showCountdown = live || (leaveBy && state.ready && next != null)
            val followingRows = rows.filter { it.id != next?.id }.take(3)
            fun countdownTime(row: Departure) = notificationCountdownTime(row.time, leaveByTravelMinutes)
            fun rowTime(row: Departure): String = when {
                leaveBy && state.ready && !row.cancelled -> "Train de ${notificationClock.format(row.time)} · Partir dans ${notificationCountdownMinutes(now, countdownTime(row))} min"
                leaveBy -> "Train de ${notificationClock.format(row.time)}"
                else -> notificationClock.format(row.time)
            }
            val (lineColor, lineTextColor) = state.journey.line.badgeColors
            return DepartureNotificationContent(
                line = state.journey.line.code,
                lineColor = lineColor,
                lineTextColor = lineTextColor,
                station = state.journey.stop.stationName,
                direction = state.journey.direction.name,
                time = next?.let { notificationClock.format(it.time) },
                platform = next?.platform?.takeIf { it.isNotBlank() }?.let {
                    (if (state.journey.line.rail) "Voie " else "Quai ") + it
                },
                status = next?.let { status(it, now, failed, state.journey.line.rail) },
                countdownAt = next?.takeIf { showCountdown }?.let(::countdownTime),
                countdownMinutes = next?.takeIf { showCountdown }?.let { notificationCountdownMinutes(now, countdownTime(it)) },
                leaveByCountdown = leaveBy,
                countdownEstimated = showCountdown && !live,
                pillCountdownMinutes = next?.takeIf { state.ready }?.let {
                    notificationCountdownMinutes(now, countdownTime(it))
                },
                following = followingRows.map { row ->
                    if (leaveBy) rowTime(row) + if (row.cancelled) " · Supprimé" else ""
                    else listOfNotNull(
                        rowTime(row),
                        row.platform.takeIf { it.isNotBlank() }?.let {
                            (if (state.journey.line.rail) "Voie " else "Quai ") + it
                        },
                        status(row, now, failed, state.journey.line.rail),
                    ).joinToString(" · ")
                },
                followingTimes = followingRows.map { row ->
                    rowTime(row) + if (row.cancelled) " (supprimé)" else ""
                },
                message = when {
                    state.error != null -> if (rows.isEmpty()) "Horaires indisponibles · Nouvel essai automatique"
                        else "Actualisation impossible · Derniers horaires conservés"
                    !state.ready -> "Chargement du trajet…"
                    state.updatedAt == null -> "Recherche des prochains départs…"
                    rows.isEmpty() && leaveBy && upcoming.isNotEmpty() -> "Aucun départ accessible pour le moment"
                    rows.isEmpty() -> "Aucun départ annoncé"
                    next == null -> "Aucun départ disponible"
                    !next.isFresh(now) -> "Horaires à actualiser · Nouvel essai automatique"
                    leaveBy && rows.any { !it.cancelled && (!it.predicted || !it.isFresh(now)) } -> "Horaires à confirmer"
                    else -> null
                },
            )
        }

        private fun status(row: Departure, now: Instant, failed: Boolean, rail: Boolean): String? = when {
            row.cancelled -> "Supprimé"
            failed || !row.isFresh(now) -> null
            !row.predicted -> "Horaire théorique"
            row.atPlatform -> if (rail) "À quai" else "À l'arrêt"
            row.delaySeconds == null -> null
            row.delaySeconds > 0 -> "+" + ceil(row.delaySeconds / 60.0).toInt() + " min de retard"
            row.delaySeconds < 0 -> "En avance"
            else -> "À l'heure"
        }
    }
}

internal fun notificationCountdownTime(departureTime: Instant, leaveByTravelMinutes: Int?): Instant =
    departureTime.minusSeconds(leaveByTravelMinutes?.let { (it + 2) * 60L } ?: 0)

private fun notificationCountdownMinutes(now: Instant, target: Instant): Int =
    ceil(java.time.Duration.between(now, target).toMillis() / 60000.0).toInt().coerceAtLeast(1)
