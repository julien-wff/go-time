package com.julien_wff.gotime.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.julien_wff.gotime.domain.Departure
import com.julien_wff.gotime.domain.Journey
import com.julien_wff.gotime.R
import com.julien_wff.gotime.ui.theme.GoTimeTheme
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

private val Paris = ZoneId.of("Europe/Paris")
private val Clock = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE).withZone(Paris)
private val FullClock = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.FRANCE).withZone(Paris)
private val DateLabel = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE).withZone(Paris)
private val Forest = Color(0xFF193E30)
private val Lime = Color(0xFFD6ECA2)

@Composable
fun DeparturesRoute(model: DeparturesViewModel, onSettings: () -> Unit = {}) {
    val state by model.state.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(Instant.now()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, model, state.ready) {
        if (!state.ready) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            model.refresh(force = true)
            while (true) {
                now = Instant.now()
                delay(1_000)
                model.refresh()
            }
        }
    }
    if (!state.ready) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                if (state.error == null) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text("Chargement du trajet…")
                } else {
                    Text(state.error!!, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = model::retrySettings) { Text("Réessayer") }
                }
            }
        }
    } else DeparturesScreen(state, now, { model.refresh(force = true) }, onSettings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeparturesScreen(state: DeparturesState, now: Instant, onRefresh: () -> Unit, onSettings: () -> Unit = {},
    onTrips: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val journey = state.journey
    val rows = state.departures.filter { !it.time.isBefore(now) }
    val next = rows.firstOrNull { !it.cancelled }
    val following = rows.filter { it.id != next?.id }
    val coolingDown = state.nextRefreshAt?.isAfter(now) == true
    CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
        PullToRefreshBox(isRefreshing = state.refreshing && state.updatedAt != null, onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item {
                    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                        if (onTrips != null) {
                            Box(Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Changer de trajet", role = Role.Button,
                                    onClick = onTrips).padding(vertical = 4.dp)) {
                                    Text(journey.stop.stationName, fontSize = 29.sp, lineHeight = 34.sp,
                                        fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp,
                                        style = MaterialTheme.typography.headlineSmall.copy(lineBreak = LineBreak.Heading),
                                        modifier = Modifier.padding(end = 48.dp).semantics { heading() })
                                    Spacer(Modifier.height(12.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        LineBadge(journey.line)
                                        Spacer(Modifier.width(12.dp))
                                        Text("Vers ${journey.direction.name}", style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.weight(1f))
                                        Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                                            Surface(shape = MaterialTheme.shapes.small,
                                                color = colors.surfaceVariant, contentColor = colors.onSurfaceVariant,
                                                modifier = Modifier.size(32.dp)) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(painterResource(R.drawable.ic_swap_trips), null)
                                                }
                                            }
                                        }
                                    }
                                }
                                IconButton(onClick = onSettings, modifier = Modifier.align(Alignment.TopEnd)) {
                                    Icon(painterResource(R.drawable.ic_settings), "Paramètres")
                                }
                            }
                        } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(journey.stop.stationName, fontSize = 29.sp, lineHeight = 34.sp,
                                fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp,
                                modifier = Modifier.weight(1f).semantics { heading() })
                            IconButton(onClick = onSettings) {
                                Icon(painterResource(R.drawable.ic_settings), contentDescription = "Paramètres")
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LineBadge(journey.line)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Direction", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                                Text(journey.direction.name, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        }
                        Spacer(Modifier.height(24.dp))
                        HorizontalDivider(color = colors.outlineVariant)
                        Spacer(Modifier.height(12.dp))
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Prochains départs", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                            Text(DateLabel.format(now).replaceFirstChar { it.titlecase(Locale.FRANCE) }, fontSize = 12.sp, color = colors.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
                if (state.error != null) item {
                    Surface(Modifier.widthIn(max = 600.dp).fillMaxWidth(), color = colors.errorContainer, shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Horaires indisponibles", fontWeight = FontWeight.SemiBold, color = colors.onErrorContainer)
                            Spacer(Modifier.height(4.dp))
                            Text(state.error, color = colors.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                            if (rows.isNotEmpty()) Text("Dernières données conservées ci-dessous.", color = colors.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                if (next != null) item {
                    NextDeparture(next, now, state.error != null, journey)
                    Spacer(Modifier.height(24.dp))
                }
                if (state.refreshing && state.updatedAt == null) item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.height(18.dp))
                        Text("Recherche des prochains départs…", color = colors.onSurfaceVariant)
                    }
                } else if (state.updatedAt == null && state.error == null && coolingDown) item {
                    Text("Chargement du trajet dans ${ceil(Duration.between(now, state.nextRefreshAt).toMillis() / 1000.0).toLong().coerceAtMost(60)} s",
                        Modifier.padding(vertical = 32.dp), color = colors.onSurfaceVariant)
                } else if (rows.isEmpty() && state.error == null) item {
                    Surface(Modifier.widthIn(max = 600.dp).fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.surface) {
                        Column(Modifier.padding(24.dp)) {
                            Text("Aucun départ annoncé", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(10.dp))
                            Text("Aucun départ vers ${journey.direction.name} dans les données reçues. Les données temps réel ne couvrent pas tous les arrêts.", color = colors.onSurfaceVariant)
                            Spacer(Modifier.height(12.dp))
                            Text("Cela ne signifie pas que la ligne est à l’arrêt.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
                if (following.isNotEmpty()) item {
                    Text("Autres départs", Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(bottom = 4.dp),
                        style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
                }
                itemsIndexed(following, key = { _, train -> train.id }) { _, train ->
                    DepartureRow(train, now, state.error != null, journey)
                }
                item {
                    Spacer(Modifier.height(24.dp))
                    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (state.refreshing) "Actualisation…" else state.updatedAt?.let { "Mis à jour à ${FullClock.format(it)}" } ?: "En attente des horaires",
                                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                                Text(if (coolingDown && !state.refreshing) {
                                    val seconds = ceil(Duration.between(now, state.nextRefreshAt).toMillis() / 1000.0).toLong().coerceAtMost(60)
                                    if (state.error != null) "Nouvel essai dans $seconds s" else "Actualisation dans $seconds s"
                                } else "Actualisation automatique", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun countdown(row: Departure, now: Instant, failed: Boolean): String? {
    if (failed || !row.isFresh(now) || !row.predicted || row.cancelled) return null
    val minutes = ceil(Duration.between(now, row.time).seconds.coerceAtLeast(0) / 60.0).toLong()
    return if (minutes <= 1) "Départ imminent" else "Dans $minutes min"
}

private fun timing(row: Departure, now: Instant, failed: Boolean, rail: Boolean): String? = when {
    row.cancelled -> "Supprimé"
    failed || !row.isFresh(now) -> null
    !row.predicted -> "Horaire théorique"
    row.atPlatform -> if (rail) "À quai" else "À l'arrêt"
    row.delaySeconds == null -> "Retard non communiqué"
    row.delaySeconds > 0 -> "+${ceil(row.delaySeconds / 60.0).toInt()} min · retard"
    row.delaySeconds < 0 -> "En avance"
    else -> "À l’heure"
}

@Composable
private fun NextDeparture(row: Departure, now: Instant, failed: Boolean, journey: Journey) {
    val remaining = countdown(row, now, failed)
    val status = timing(row, now, failed, journey.line.rail)?.takeUnless {
        it == "Horaire théorique" || it == "Retard non communiqué"
    }
    val scheduled = row.scheduled?.takeIf { Clock.format(it) != Clock.format(row.time) }
    Surface(Modifier.widthIn(max = 600.dp).fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Forest, contentColor = Color.White) {
        Column(Modifier.padding(24.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (journey.line.rail) "Le prochain train" else "Le prochain départ", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                if (row.mission.isNotBlank()) Text(row.mission, fontSize = 13.sp, color = Lime)
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(Clock.format(row.time), fontSize = 58.sp, lineHeight = 64.sp, letterSpacing = (-2).sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterVertically))
                if (journey.line.rail || row.platform.isNotBlank()) Text(if (row.platform.isBlank()) "Voie non annoncée" else "${if (journey.line.rail) "Voie" else "Quai"} ${row.platform}",
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterVertically))
            }
            if (remaining != null || status != null) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    remaining?.let { Text(it, fontSize = 18.sp, color = Lime, fontWeight = FontWeight.Medium) }
                    status?.let { Text(it, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.align(Alignment.CenterVertically)) }
                }
            }
            scheduled?.let {
                Spacer(Modifier.height(8.dp))
                Text("Prévu à ${Clock.format(it)}", fontSize = 12.sp, color = Color(0xFFC6D7CC))
            }
        }
    }
}

@Composable
private fun DepartureRow(row: Departure, now: Instant, failed: Boolean, journey: Journey) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.widthIn(min = 88.dp)) {
            Text(Clock.format(row.time), fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
                textDecoration = if (row.cancelled) TextDecoration.LineThrough else null,
                color = if (row.cancelled) colors.onSurfaceVariant else colors.onSurface)
            (if (row.cancelled) "Départ prévu" else countdown(row, now, failed))?.let {
                Text(it, fontSize = 12.sp, color = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            timing(row, now, failed, journey.line.rail)?.let {
                Text(it, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    color = if (row.cancelled) colors.error else colors.onSurface)
            }
            Text(row.mission.ifBlank { row.train.ifBlank { "Ligne ${journey.line.code}" } }, fontSize = 12.sp, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        if (journey.line.rail || row.platform.isNotBlank()) Text(if (row.platform.isBlank()) "Voie —" else "${if (journey.line.rail) "Voie" else "Quai"} ${row.platform}", fontSize = 14.sp, color = colors.onSurfaceVariant)
    }
    HorizontalDivider(Modifier.widthIn(max = 600.dp), color = colors.outlineVariant)
}

@Preview(showBackground = true)
@Composable
private fun BoardPreview() {
    val now = Instant.parse("2026-11-18T17:00:00Z")
    GoTimeTheme {
        DeparturesScreen(DeparturesState(listOf(Departure("preview", now.plusSeconds(420), now.plusSeconds(420), now,
            now.plusSeconds(180), "131051", "ERMU", "5", "onTime", true, 0, false)), updatedAt = now), now, {})
    }
}
