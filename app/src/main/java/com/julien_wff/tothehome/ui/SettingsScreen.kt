package com.julien_wff.tothehome.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.julien_wff.tothehome.R
import com.julien_wff.tothehome.domain.TransitLine
import java.text.Normalizer
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsState,
    onBack: () -> Unit,
    onOpenPicker: (JourneyPicker) -> Unit,
    onSearch: (String) -> Unit,
    onSelect: (String) -> Unit,
    onSave: () -> Unit,
    notifications: @Composable () -> Unit = {},
) {
    val title = when (state.picker) {
        JourneyPicker.Mode -> "Choisir un transport"
        JourneyPicker.Line -> "Choisir une ligne"
        JourneyPicker.Stop -> "Choisir un arrêt"
        JourneyPicker.Direction -> "Choisir une direction"
        null -> "Paramètres"
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(title = { Text(title) }, navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_back), contentDescription = "Retour")
                }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding(), contentAlignment = Alignment.TopCenter) {
            if (state.picker != null) {
                JourneyChoices(state, onSearch, onSelect, { onOpenPicker(state.picker) })
            } else {
                LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize(), contentPadding = PaddingValues(24.dp)) {
                    item {
                        Text("Mon trajet", style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                        Spacer(Modifier.height(8.dp))
                        Text("Retrouvez les prochains départs de votre trajet habituel.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(24.dp))
                        JourneyField("Ligne", state.line?.let { "${it.mode} ${it.code}".trim() } ?: "Choisir une ligne",
                            state.line?.network.orEmpty(), !state.saving) { onOpenPicker(JourneyPicker.Mode) }
                        JourneyField("Station ou arrêt", state.stop?.name ?: "Choisir un arrêt", "",
                            state.line != null && !state.saving) { onOpenPicker(JourneyPicker.Stop) }
                        JourneyField("Direction", state.direction?.name ?: "Choisir un terminus", "",
                            state.stop != null && !state.saving) { onOpenPicker(JourneyPicker.Direction) }
                        Spacer(Modifier.height(16.dp))
                        Text("Seuls les départs ayant ce terminus seront affichés. Les choix proposés sont les destinations principales de la ligne.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        state.saveError?.let {
                            Spacer(Modifier.height(24.dp))
                            Text(it, color = MaterialTheme.colorScheme.error)
                        }
                        Spacer(Modifier.height(32.dp))
                        Button(onClick = onSave, enabled = state.canSave, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            if (state.saving) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(12.dp))
                            }
                            Text(if (state.saving) "Enregistrement…" else "Enregistrer")
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Le trajet actuel reste affiché jusqu'à l'enregistrement.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    item {
                        Spacer(Modifier.height(28.dp))
                        notifications()
                    }
                }
            }
        }
    }
}

@Composable
private fun JourneyField(label: String, value: String, detail: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, enabled = enabled, color = colors.background,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { role = Role.Button }) {
        Row(Modifier.padding(vertical = 20.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium,
                    color = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f))
                Spacer(Modifier.height(6.dp))
                Text(value, style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f))
                if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Spacer(Modifier.width(16.dp))
            Icon(painterResource(R.drawable.ic_chevron), contentDescription = null,
                tint = colors.onSurface.copy(alpha = if (enabled) 0.6f else 0.38f))
        }
    }
    HorizontalDivider(color = colors.outlineVariant)
}

private data class Choice(val id: String, val title: String, val detail: String = "", val line: TransitLine? = null) {
    val searchable = searchKey("$title $detail ${line?.name.orEmpty()}")
}

private fun searchKey(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

@Composable
private fun JourneyChoices(state: SettingsState, onSearch: (String) -> Unit, onSelect: (String) -> Unit, onRetry: () -> Unit) {
    val choices = remember(state.picker, state.selectedMode, state.lines, state.stops, state.directions) {
        when (state.picker) {
            JourneyPicker.Mode -> state.lines.map { it.transportMode() }.distinct()
                .sortedWith(compareBy<String> {
                    listOf("Bus", "Tramway", "Métro", "Transilien", "RER").indexOf(it).let { index -> if (index < 0) 5 else index }
                }.thenBy { it }).map { Choice(it, it) }
            JourneyPicker.Line -> state.lines.filter { state.selectedMode == null || it.transportMode() == state.selectedMode }
                .map { Choice(it.id, "${it.mode} ${it.code}".trim(), it.network, it) }
            JourneyPicker.Stop -> state.stops.map { Choice(it.id, it.name) }
            JourneyPicker.Direction -> state.directions.map { Choice(it.id, it.name) }
            null -> emptyList()
        }
    }
    val filtered = remember(choices, state.query) {
        val words = searchKey(state.query).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        choices.filter { choice -> words.all { it in choice.searchable } }
    }
    val selectedId = when (state.picker) {
        JourneyPicker.Mode -> null
        JourneyPicker.Line -> state.line?.id
        JourneyPicker.Stop -> state.selectedStopId ?: state.stop?.id
        JourneyPicker.Direction -> state.selectedDirectionId ?: state.direction?.id
        null -> null
    }
    Column(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
        if (state.picker != JourneyPicker.Mode) OutlinedTextField(value = state.query, onValueChange = onSearch, singleLine = true,
            label = { Text("Rechercher") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)
                .testTag("journey_search"))
        if (state.loading || state.error != null || filtered.isEmpty()) {
            Column(Modifier.fillMaxWidth().weight(1f).padding(24.dp), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (state.loading) {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.height(16.dp))
                    Text("Chargement des choix…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (state.error != null) {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry) { Text("Réessayer") }
                } else {
                    Text("Aucun résultat", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(if (state.query.isBlank()) "Aucun choix disponible pour cette ligne." else "Essayez un autre nom ou numéro.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(filtered, key = { it.id }) { choice ->
                    Surface(onClick = { onSelect(choice.id) }, color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                            role = if (state.picker == JourneyPicker.Mode) Role.Button else Role.RadioButton
                            if (state.picker != JourneyPicker.Mode) selected = choice.id == selectedId
                        }) {
                        Row(Modifier.padding(horizontal = 24.dp, vertical = 16.dp).heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            choice.line?.let { LineBadge(it); Spacer(Modifier.width(16.dp)) }
                            Column(Modifier.weight(1f)) {
                                Text(choice.title, style = MaterialTheme.typography.bodyLarge)
                                if (choice.detail.isNotBlank()) Text(choice.detail, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (state.picker == JourneyPicker.Mode) {
                                Icon(painterResource(R.drawable.ic_chevron), contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else RadioButton(selected = choice.id == selectedId, onClick = null)
                        }
                    }
                }
            }
        }
    }
}
