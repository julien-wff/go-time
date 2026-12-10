package com.julien_wff.gotime.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.julien_wff.gotime.data.ApiUsageState
import com.julien_wff.gotime.data.QuotaApi
import com.julien_wff.gotime.data.QuotaReading
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ApiUsageContent(state: ApiUsageState, onRefresh: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(Instant.now(), state.readings, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val deadlines = state.readings.values.map { it.resetsAt }
            while (true) {
                val current = Instant.now()
                value = current
                val next = deadlines.filter { it.isAfter(current) }.minOrNull() ?: break
                delay(Duration.between(current, next).toMillis().coerceAtLeast(1L))
            }
        }
    }
    val readings = QuotaApi.entries.mapNotNull { api ->
        state.readings[api]?.takeIf { it.resetsAt.isAfter(now) }?.let { api to it }
    }
    PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().semantics {
                if (!state.refreshing) customActions = listOf(CustomAccessibilityAction("Actualiser") {
                    onRefresh()
                    true
                })
            },
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (readings.isNotEmpty()) {
                item {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            readings.forEachIndexed { index, (api, reading) ->
                                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                QuotaRow(api, reading)
                            }
                        }
                    }
                }
            }
            if (state.incomplete) {
                item {
                    Text(
                        if (readings.isEmpty()) "Aucun relevé disponible. Tirez vers le bas pour réessayer."
                        else "Certains relevés n’ont pas pu être actualisés.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuotaRow(api: QuotaApi, reading: QuotaReading) {
    val label = when (api) {
        QuotaApi.Departures -> "PRIM · Prochains passages"
        QuotaApi.Navitia -> "PRIM · Navitia"
        QuotaApi.Relations -> "IDFM · Relations entre arrêts"
    }
    val colors = MaterialTheme.colorScheme
    val numbers = remember { NumberFormat.getIntegerInstance(Locale.FRANCE) }
    val exhausted = reading.remaining == 0L
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Text("${numbers.format(reading.used)} / ${numbers.format(reading.allowance)} requêtes",
            style = MaterialTheme.typography.titleMedium)
        LinearProgressIndicator(
            progress = { (reading.used.toDouble() / reading.allowance).toFloat() },
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            color = if (exhausted) colors.error else colors.primary,
            trackColor = colors.surfaceVariant,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
        if (exhausted) Text("Quota atteint", style = MaterialTheme.typography.bodySmall, color = colors.error)
    }
}
