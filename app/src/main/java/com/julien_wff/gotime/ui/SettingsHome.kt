package com.julien_wff.gotime.ui

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.app.ActivityCompat
import com.julien_wff.gotime.R
import com.julien_wff.gotime.domain.*
import com.julien_wff.gotime.notifications.*
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsHome(journey: Journey, onBack: () -> Unit, onJourney: () -> Unit,
    routine: WorkRoutineController?, notifications: NotificationController?, onLocation: () -> Unit) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { TopAppBar(title = { Text("Paramètres") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), "Retour") }
        }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)) },
        contentWindowInsets = WindowInsets.safeDrawing) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize(), contentPadding = PaddingValues(24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)) {
                item {
                    SettingsHeading("Mon trajet")
                    Spacer(Modifier.height(8.dp))
                    Surface(onClick = onJourney, color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(vertical = 16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            LineBadge(journey.line)
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(journey.stop.name, style = MaterialTheme.typography.titleMedium)
                                Text("Vers ${journey.direction.name}", style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(painterResource(R.drawable.ic_chevron), contentDescription = "Modifier le trajet",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    SettingsDivider()
                }
                if (routine != null) item { WorkRoutineSettings(routine, onLocation, notifications) }
                if (notifications != null) item {
                    val routineState = routine?.state?.collectAsStateWithLifecycle()?.value
                    val automatic = routineState?.record?.session
                    NotificationSettingsSection(notifications, showAccessAction =
                        routineState?.record?.routine?.enabled != true || routineState.issue != "Autoriser les notifications",
                        activeSession = automatic)
                }
            }
        }
    }
}

@Composable
internal fun ActiveRoutineSession(session: WorkSession, trackedTrip: String? = null, onStop: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.ic_departure_notification), null, Modifier.size(24.dp))
                Column(Modifier.weight(1f)) {
                    Text(when (session.phase) {
                        WorkPhase.Walking -> "Arr\u00eat pr\u00e9vu \u00e0 " +
                            DateTimeFormatter.ofPattern("HH:mm").withZone(WorkZone).format(session.deadline)
                        WorkPhase.Checking -> "V\u00e9rification de votre pr\u00e9sence\u2026"
                        WorkPhase.AtWork -> if (trackedTrip == null) "Au travail" else "Dans la zone de départ"
                    }, style = MaterialTheme.typography.titleMedium)
                    trackedTrip?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            OutlinedButton(onClick = onStop,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.35f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Arr\u00eater le suivi")
            }
        }
    }
}

@Composable
internal fun SettingsHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() })
}

@Composable
internal fun SettingsRow(title: String, value: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(Modifier.padding(vertical = 16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (value != null) {
                    Text(value, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(16.dp))
            Icon(painterResource(R.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun SettingsAccessAction(title: String, action: String, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Button(onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(action) }
        }
    }
}

@Composable
private fun WorkRoutineSettings(controller: WorkRoutineController, onLocation: () -> Unit, notifications: NotificationController?) {
    val state by controller.state.collectAsStateWithLifecycle()
    val notificationState = notifications?.state?.collectAsStateWithLifecycle()?.value
    val routine = state.record.routine
    val context = LocalContext.current
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    var askedLocation by rememberSaveable { mutableStateOf(false) }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    val backgroundPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        controller.reconcile()
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        controller.reconcile()
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        controller.reconcile()
    }
    val work = routine.location
    val address by produceState<String?>(null, work?.latitude, work?.longitude) {
        value = null
        if (work != null) value = controller.addresses.address(work.latitude, work.longitude)
    }
    fun appSettings() { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        "package:${context.packageName}".toUri())) }
    val fixAccess: () -> Unit = {
        when {
            routine.location == null && routine.placeId == null -> onLocation()
            state.issue == "Autoriser les notifications" -> {
                if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
                    (!askedNotifications || context.activity()?.let {
                        ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.POST_NOTIFICATIONS) } == true)) {
                    askedNotifications = true
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
            !controller.locations.precise -> {
                if (askedLocation && context.activity()?.let {
                    ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.ACCESS_FINE_LOCATION) } != true) appSettings()
                else {
                    askedLocation = true
                    locationPermission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                }
            }
            !controller.locations.background -> dialog = "background"
            !controller.locations.enabled -> context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            !context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms() ->
                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()))
            else -> appSettings()
        }
    }
    WorkRoutineSettingsContent(state, { controller.saveRoutine { r -> r.copy(enabled = it) } }, onLocation,
        { dialog = "time" }, { dialog = "duration" }, fixAccess, address,
        onStartNow = controller::startNow,
        onStartFailure = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() },
        manualMonitoring = notificationState == null || !notificationState.ready || notificationState.saving || notificationState.enabled)
    when (dialog) {
        "time" -> RoutineTimeDialog(routine.checkTime, { dialog = null }) { time ->
            controller.saveRoutine { it.copy(checkTime = time) }; dialog = null
        }
        "duration" -> RoutineDurationDialog(routine.travelMinutes, { dialog = null }) { minutes ->
            controller.saveRoutine { it.copy(travelMinutes = minutes) }; dialog = null
        }
        "background" -> AlertDialog(onDismissRequest = { dialog = null },
            title = { Text("Vérifier votre présence au travail") },
            text = { Text("La position est utilisée à l'heure choisie et pendant le suivi automatique, même lorsque l'application est fermée. " +
                "Choisissez « ${context.packageManager.backgroundPermissionOptionLabel} » sur l'écran suivant.") },
            confirmButton = { TextButton(onClick = {
                dialog = null
                backgroundPermission.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }) { Text("Continuer") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Plus tard") } })
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
internal fun WorkRoutineSettingsContent(state: WorkRoutineState, onEnabled: (Boolean) -> Unit,
    onLocation: () -> Unit, onTime: () -> Unit, onDuration: () -> Unit, onFixAccess: () -> Unit,
    address: String? = null, onStartNow: () -> Unit = {}, manualMonitoring: Boolean = false,
    onStartFailure: (String) -> Unit = {}) {
    val routine = state.record.routine
    val editable = state.ready && !state.saving
    var awaitingStartResult by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(awaitingStartResult, state.starting, state.error, state.record.outcome, state.record.session?.phase) {
        if (awaitingStartResult && !state.starting) {
            if (state.record.session?.phase == WorkPhase.AtWork) awaitingStartResult = false
            else (state.error ?: state.record.outcome)?.let {
                awaitingStartResult = false
                onStartFailure(it)
            }
        }
    }
    Column {
        SettingsHeading("Départ automatique")
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().toggleable(routine.enabled, enabled = editable, role = Role.Switch,
            onValueChange = onEnabled).padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Du lundi au vendredi", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.width(16.dp))
            Switch(routine.enabled, onCheckedChange = null, enabled = editable)
        }
        SettingsRow("Lieu de travail", routine.location?.let {
            (address ?: String.format(Locale.FRANCE, "%.5f, %.5f", it.latitude, it.longitude)) + "\nRayon de ${it.radiusMeters} m"
        } ?: if (routine.placeId != null) "Lieu à actualiser" else "Choisir sur la carte", editable, onLocation)
        SettingsRow("Heure de vérification", routine.checkTime.format(DateTimeFormatter.ofPattern("HH:mm")), editable, onTime)
        SettingsRow("Temps jusqu'à la gare", "${routine.travelMinutes} min", editable, onDuration)
        if (routine.enabled && state.issue != null) {
            val (title, action) = when {
                routine.location == null && routine.placeId == null -> "Lieu de travail manquant" to "Choisir le lieu de travail"
                state.issue == "Autoriser les notifications" -> "Notifications bloquées" to "Autoriser les notifications"
                state.issue == "Autoriser la position précise" -> "Position précise requise" to "Autoriser la position précise"
                state.issue == "Autoriser la position en permanence" -> "Localisation en arrière-plan" to "Autoriser en permanence"
                state.issue == "Activer la localisation" -> "Localisation désactivée" to "Activer la localisation"
                state.issue == "Autoriser les alarmes et rappels" -> "Heure de vérification non autorisée" to "Autoriser les alarmes et rappels"
                else -> "Départ automatique en pause" to state.issue
            }
            SettingsAccessAction(title, action, editable, onFixAccess)
        } else if (state.nextCheck != null) {
            Spacer(Modifier.height(12.dp))
            Text("Prochaine vérification : " + DateTimeFormatter.ofPattern("EEEE d MMMM à HH:mm", Locale.FRANCE)
                .withZone(WorkZone).format(state.nextCheck), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary)
        }
        if (routine.enabled) {
            val checking = state.starting || state.record.session?.phase == WorkPhase.Checking
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = { awaitingStartResult = true; onStartNow() },
                enabled = editable && state.issue == null && !manualMonitoring && !checking && state.record.session == null,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                if (checking) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Text(when {
                    checking -> "Vérification de votre présence…"
                    state.record.session != null || manualMonitoring -> "Suivi en cours"
                    else -> "Démarrer maintenant"
                })
            }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        SettingsDivider()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoutineTimeDialog(initial: LocalTime, onDismiss: () -> Unit, onSave: (LocalTime) -> Unit) {
    val time = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Heure de vérification") },
        text = { TimeInput(time) }, confirmButton = { TextButton(onClick = { onSave(LocalTime.of(time.hour, time.minute)) }) { Text("Valider") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } })
}

@Composable
internal fun RoutineDurationDialog(initial: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial.toString()) }
    val value = text.toIntOrNull()?.takeIf { it in 1..120 }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Temps jusqu'à la gare") },
        text = { OutlinedTextField(text, { if (it.length <= 3 && it.all(Char::isDigit)) text = it },
            label = { Text("Minutes") }, supportingText = { Text("Entre 1 et 120 minutes") },
            isError = value == null, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
        confirmButton = { TextButton(onClick = { value?.let(onSave) }, enabled = value != null) { Text("Valider") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } })
}
