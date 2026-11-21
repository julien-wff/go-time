package com.julien_wff.tothehome.notifications

import com.julien_wff.tothehome.domain.Departure
import com.julien_wff.tothehome.domain.DepartureBoardState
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
) {
    val route get() = station + " → " + direction
    val title get() = if (time != null) line + " · Départ à " + time else line + " · Prochains départs"
    val summary get() = listOfNotNull(platform, status, message).joinToString(" · ")

    companion object {
        fun from(state: DepartureBoardState, now: Instant): DepartureNotificationContent {
            val rows = state.departures.filter { it.time.isAfter(now) }
            val next = rows.firstOrNull { !it.cancelled }
            val failed = state.error != null || !state.ready
            val live = next != null && !failed && next.predicted && next.isFresh(now)
            return DepartureNotificationContent(
                line = state.journey.line.code,
                lineColor = state.journey.line.color,
                lineTextColor = state.journey.line.textColor,
                station = state.journey.stop.name.replace(Regex(" \\([^()]*\\)$"), ""),
                direction = state.journey.direction.name,
                time = next?.let { notificationClock.format(it.time) },
                platform = next?.platform?.takeIf { it.isNotBlank() }?.let {
                    (if (state.journey.line.rail) "Voie " else "Quai ") + it
                },
                status = next?.let { status(it, now, failed, state.journey.line.rail) },
                countdownAt = next?.time?.takeIf { live },
                countdownMinutes = next?.time?.takeIf { live }?.let {
                    ceil(java.time.Duration.between(now, it).toMillis() / 60000.0).toInt().coerceAtLeast(1)
                },
                following = rows.filter { it.id != next?.id }.take(3).map { row ->
                    listOfNotNull(
                        notificationClock.format(row.time),
                        row.platform.takeIf { it.isNotBlank() }?.let {
                            (if (state.journey.line.rail) "Voie " else "Quai ") + it
                        },
                        status(row, now, failed, state.journey.line.rail),
                    ).joinToString(" · ")
                },
                followingTimes = rows.filter { it.id != next?.id }.take(3).map { row ->
                    notificationClock.format(row.time) + if (row.cancelled) " (supprimé)" else ""
                },
                message = when {
                    state.error != null -> if (rows.isEmpty()) "Horaires indisponibles · Nouvel essai automatique"
                        else "Actualisation impossible · Derniers horaires conservés"
                    !state.ready -> "Chargement du trajet…"
                    state.updatedAt == null -> "Recherche des prochains départs…"
                    rows.isEmpty() -> "Aucun départ annoncé"
                    next == null -> "Aucun départ disponible"
                    !next.isFresh(now) -> "Horaires à actualiser · Nouvel essai automatique"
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
