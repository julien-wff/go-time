package com.julien_wff.gotime.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.julien_wff.gotime.R
import com.julien_wff.gotime.GoTimeApplication
import com.julien_wff.gotime.data.DeparturesMonitor
import com.julien_wff.gotime.data.WorkMotionProvider
import com.julien_wff.gotime.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsRoute(app: GoTimeApplication, editor: SettingsViewModel, foreground: Int, notice: Int, noticeTrip: String?) {
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val editing by editor.state.collectAsStateWithLifecycle()
    val automatic by app.routine.state.collectAsStateWithLifecycle()
    val notification by app.notifications.state.collectAsStateWithLifecycle()
    var library by remember { mutableStateOf<TripLibrary?>(null) }
    var readError by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableStateOf("board") }
    var returnPage by rememberSaveable { mutableStateOf("board") }
    var listBack by rememberSaveable { mutableStateOf("settings") }
    var chooser by rememberSaveable { mutableStateOf(false) }
    var deletion by rememberSaveable { mutableStateOf<String?>(null) }
    var handledNotice by rememberSaveable { mutableIntStateOf(0) }
    var handledForeground by rememberSaveable { mutableIntStateOf(-1) }
    var locating by remember { mutableStateOf(false) }
    var locationJob by remember { mutableStateOf<Job?>(null) }
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { locationJob?.cancel() }

    fun write(action: suspend () -> Unit) {
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { snack.showSnackbar("Modification non enregistrée. Réessayez.") }
        }
    }

    fun select(id: String) {
        locationJob?.cancel()
        chooser = false
        page = "board"
        write { app.trips.select(id) }
    }

    fun nearby(saved: TripLibrary) {
        val provider = app.routine.locations
        if (saved.trips.size < 2 || !provider.foreground || !provider.enabled) return
        val now = Instant.now()
        val zones = saved.trips.mapNotNull { trip ->
            trip.routine.location?.takeUnless { it.expired(now) }?.let { trip to it }
        }
        if (zones.isEmpty()) return
        locationJob?.cancel()
        locationJob = scope.launch {
            locating = true
            try {
                val fix = provider.current(timeoutMillis = 2_000, allowApproximate = true) ?: return@launch
                val ranked = zones.map { (trip, zone) -> trip to provider.distance(fix, zone) }.sortedBy { it.second }
                val nearest = ranked.first()
                if (ranked.getOrNull(1)?.let { it.second - nearest.second <= 2 * fix.accuracy } != true) {
                    app.trips.select(nearest.first.id)
                    chooser = false
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Keep the last viewed trip if selection cannot be saved. */ }
            finally { locating = false }
        }
    }

    var askedForPosition by rememberSaveable { mutableStateOf(false) }
    val positionPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        library?.let(::nearby)
    }
    val positionSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        library?.let(::nearby)
    }
    LaunchedEffect(retry) {
        readError = false
        app.trips.library.catch { readError = true }.collect { library = it }
    }
    LaunchedEffect(foreground, notice, library != null) {
        val saved = library ?: return@LaunchedEffect
        if (notice != handledNotice) {
            handledNotice = notice
            handledForeground = foreground
            locationJob?.cancel()
            page = "board"
            chooser = false
            editor.close()
            saved.trip(noticeTrip)?.let { select(it.id) }
        } else if (foreground != handledForeground) {
            handledForeground = foreground
            if (page == "board" && !chooser) nearby(saved)
        }
        // Refresh Places coordinates for trips used only for foreground selection.
        saved.trips.filter { it.routine.placeId != null && it.routine.location?.needsRefresh(Instant.now()) != false }
            .forEach { app.routine.refreshZone(it) }
    }
    LaunchedEffect(foreground, automatic.ready, notification.ready) {
        if (automatic.ready && notification.ready && automatic.record.session != null &&
            app.routine.missingAccess() == null) app.routine.startService(com.julien_wff.gotime.notifications.WorkRoutineController.RESTORE)
    }
    LaunchedEffect(editing.saved) {
        if (editing.saved) {
            val needsAccess = editing.routine.enabled && editing.originalTrip?.routine?.enabled != true &&
                app.routine.missingAccess() != null
            val persisted = if (needsAccess) app.trips.library.first().trip(editing.tripId) else null
            if (persisted != null) editor.openTrip(persisted)
            else {
                page = returnPage
                editor.close()
            }
        }
    }
    LaunchedEffect(Unit) {
        if (page in setOf("edit", "map") && editor.state.value.tripId == null) page = returnPage
    }

    fun edit(trip: SavedTrip?, from: String) {
        locationJob?.cancel()
        chooser = false
        returnPage = from
        editor.openTrip(trip)
        page = "edit"
    }

    fun back() {
        when (page) {
            "map" -> page = "edit"
            "edit" -> if (editing.picker != null) editor.closePicker()
                else if (!editing.saving) { editor.close(); page = returnPage }
            "trips" -> page = listBack
            "apiUsage" -> page = "settings"
            else -> page = "board"
        }
    }
    BackHandler(page != "board", onBack = ::back)

    Box(Modifier.fillMaxSize()) {
        val saved = library
        val selected = saved?.lastViewed
        when {
            readError -> Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Impossible de charger les trajets.")
                    TextButton(onClick = { retry++ }) { Text("Réessayer") }
                }
            }
            saved == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            page == "map" -> WorkLocationPicker(app.routine, editing.routine.location, ::back,
                editing.routine.placeId, editing.routine.radiusMeters) { zone ->
                editor.editRoutine { it.copy(location = zone, placeId = zone.placeId, radiusMeters = zone.radiusMeters) }
                page = "edit"
            }
            page == "edit" -> SettingsScreen(editing, ::back, editor::openPicker, editor::search,
                editor::select, editor::save, tripFields = {
                    TripFields(app, editor, editing, saved.trip(editing.tripId), automatic.starting,
                        automatic.record.session != null || notification.enabled, app.routine.missingAccess(), { page = "map" },
                        { deletion = editing.tripId })
                })
            page == "trips" -> TripPage("Mes trajets", ::back) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(saved.trips, key = { it.id }) { trip -> TripRow(trip) { edit(trip, "trips") } }
                    item { TextButton(onClick = { edit(null, "trips") }) { Text("Ajouter un trajet") } }
                }
            }
            page == "settings" -> TripPage("Paramètres", ::back) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp)) {
                    item {
                        SettingsRow("Mes trajets", selected?.title.orEmpty()) { listBack = "settings"; page = "trips" }
                        SettingsDivider()
                        Spacer(Modifier.height(24.dp))
                        val tracked = saved.trip(automatic.record.session?.tripId ?: notification.tripId)
                        NotificationSettingsSection(app.notifications, activeSession = automatic.record.session,
                            tripScoped = true, tripId = selected?.id, trackedTrip = tracked?.let {
                                it.name.ifBlank { it.route }
                            })
                    }
                    item {
                        SettingsDivider()
                        SettingsRow("Consommation des API") { page = "apiUsage" }
                    }
                }
            }
            page == "apiUsage" -> TripPage("Consommation des API", ::back) {
                val usage by app.apiUsage.state.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) {
                    app.apiUsage.refresh(selected?.journey)
                }
                ApiUsageContent(usage) { app.apiUsage.refresh(selected?.journey) }
            }
            selected == null -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                IconButton(onClick = { page = "settings" }, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(painterResource(R.drawable.ic_settings), "Paramètres")
                }
                Button(onClick = { edit(null, "board") }, modifier = Modifier.align(Alignment.Center)) {
                    Text("Ajouter un trajet")
                }
            }
            else -> TripBoard(app.departures, selected.journey, locating,
                { locationJob?.cancel(); page = "settings" }, { locationJob?.cancel(); chooser = true })
        }
        if (chooser && saved != null) {
            ModalBottomSheet(onDismissRequest = { chooser = false }, sheetMaxWidth = 600.dp,
                sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp)) {
                    var query by rememberSaveable { mutableStateOf("") }
                    SettingsHeading("Mes trajets")
                    if (saved.trips.size > 8) OutlinedTextField(query, { query = it }, singleLine = true,
                        label = { Text("Rechercher un trajet") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    val matching = saved.trips.filter { searchKey("${it.name} ${it.route} ${it.journey.line.code}").contains(searchKey(query)) }
                    LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(matching, key = { it.id }) { trip -> TripRow(trip, trip.id == selected?.id) { select(trip.id) } }
                        if (matching.isEmpty()) item { Text("Aucun trajet trouvé", Modifier.padding(vertical = 16.dp)) }
                    }
                    if (saved.trips.size > 1 && saved.trips.any { it.routine.location != null } &&
                        (!app.routine.locations.foreground || !app.routine.locations.enabled)) {
                        TextButton(onClick = {
                            when {
                                !app.routine.locations.enabled -> positionSettings.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                askedForPosition -> positionSettings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    "package:${context.packageName}".toUri()))
                                else -> {
                                    askedForPosition = true
                                    positionPermission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                                }
                            }
                        }) { Text("Utiliser ma position") }
                    }
                    HorizontalDivider()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { edit(null, "board") }) { Text("Ajouter un trajet") }
                        TextButton(onClick = { chooser = false; listBack = "board"; page = "trips" }) { Text("Gérer les trajets") }
                    }
                }
            }
        }
        saved?.trip(deletion)?.let { trip ->
            val tracked = automatic.record.session?.tripId == trip.id || (notification.enabled && notification.tripId == trip.id)
            AlertDialog(onDismissRequest = { deletion = null }, title = { Text("Supprimer ce trajet ?") },
                text = { Text(if (tracked) "${trip.name.ifBlank { trip.route }}\nLe suivi en cours sera arrêté." else trip.name.ifBlank { trip.route }) },
                confirmButton = { TextButton(onClick = {
                    deletion = null
                    write { app.trips.delete(trip.id); editor.close(); page = returnPage }
                }) { Text("Supprimer") } },
                dismissButton = { TextButton(onClick = { deletion = null }) { Text("Annuler") } })
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(title = { Text(title) }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), "Retour") }
        })
    }) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 600.dp).fillMaxSize()) { content() }
        }
    }
}

@Composable
private fun TripRow(trip: SavedTrip, active: Boolean? = null, onClick: () -> Unit) {
    Surface(onClick = onClick, color = if (active == true) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().semantics { if (active != null) selected = active }) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp).heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            LineBadge(trip.journey.line)
            Column(Modifier.weight(1f)) {
                Text(trip.title, style = MaterialTheme.typography.titleMedium)
                Text(if (trip.name.isBlank()) "Vers ${trip.journey.direction.name}" else trip.route,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (active == true) Text("✓", modifier = Modifier.clearAndSetSemantics {}, color = MaterialTheme.colorScheme.primary)
            if (active == null) Icon(painterResource(R.drawable.ic_chevron), null)
        }
    }
}

@Composable
private fun TripBoard(monitor: DeparturesMonitor, journey: Journey, locating: Boolean, onSettings: () -> Unit, onTrips: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val flow = remember(monitor, journey, locating) {
        if (locating) emptyFlow() else monitor.observe(journey, refreshOnStart = true)
    }
    val loading = DepartureBoardState(journey = journey, refreshing = true)
    val board by key(journey, locating) { flow.collectAsStateWithLifecycle(loading) }
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(owner, journey, locating) {
        if (!locating) owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = Instant.now()
                delay(1_000)
                monitor.refresh(journey)
            }
        }
    }
    DeparturesScreen(board, now, { if (!locating) monitor.refresh(journey, force = true) }, onSettings, onTrips)
}

@Composable
private fun TripFields(app: GoTimeApplication, editor: SettingsViewModel, draft: SettingsState,
    saved: SavedTrip?, checking: Boolean, tracking: Boolean, access: String?, onMap: () -> Unit, onDelete: () -> Unit) {
    val routine = draft.routine
    val zone = routine.location
    val address by produceState<String?>(null, zone?.latitude, zone?.longitude) {
        value = zone?.let { app.routine.addresses.address(it.latitude, it.longitude) }
    }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    Spacer(Modifier.height(16.dp))
    OutlinedTextField(draft.tripName, editor::nameTrip, modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Nom du trajet (facultatif)") }, enabled = !draft.saving)
    Spacer(Modifier.height(12.dp))
    SettingsRow("Zone de départ", zone?.let { address?.let { name -> "$name · ${it.radiusMeters} m" }
        ?: "Rayon de ${it.radiusMeters} m" } ?: if (routine.placeId != null) "Zone à actualiser" else "Choisir sur la carte",
        !draft.saving, onMap)
    if (zone != null || routine.placeId != null) TextButton(onClick = {
        editor.editRoutine { it.copy(location = null, placeId = null, enabled = false) }
    }, enabled = !draft.saving) { Text("Retirer la zone") }
    HorizontalDivider()
    val canEnable = zone != null || routine.placeId != null
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Détection automatique", style = MaterialTheme.typography.bodyLarge)
            if (!canEnable) Text("Choisissez une zone de départ", style = MaterialTheme.typography.bodySmall)
        }
        Switch(routine.enabled, { enabled -> editor.editRoutine { it.copy(enabled = enabled) } },
            enabled = canEnable && !draft.saving, modifier = Modifier.semantics { contentDescription = "Détection automatique" })
    }
    if (routine.enabled) {
        SettingsRow("Heure de vérification", routine.checkTime.toString(), !draft.saving) { dialog = "time" }
        WeekdaySelector(routine.days, !draft.saving) { day ->
            editor.editRoutine { it.copy(days = if (day in it.days) it.days - day else it.days + day) }
        }
        if (routine.days.isEmpty()) Text("Sélectionnez au moins un jour", color = MaterialTheme.colorScheme.error)
        SettingsRow("Temps jusqu’à l’arrêt", "${routine.travelMinutes} min", !draft.saving) { dialog = "duration" }
        if (saved?.routine?.enabled == true && saved.routine == routine) {
            if (access != null) TripAccessAction(access, app)
            else if (!tracking) {
                FilledTonalButton(onClick = { app.routine.startNow(saved.id) }, enabled = !checking) {
                    Text(if (checking) "Vérification en cours…" else "Démarrer maintenant")
                }
                saved.outcome?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            if (access == null) WalkingPermissionAction(app.workMotion)
        }
    }
    if (saved != null) TextButton(onClick = onDelete, enabled = !draft.saving,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Supprimer le trajet") }
    when (dialog) {
        "time" -> RoutineTimeDialog(routine.checkTime, { dialog = null }) { time ->
            editor.editRoutine { it.copy(checkTime = time) }; dialog = null
        }
        "duration" -> RoutineDurationDialog(routine.travelMinutes, { dialog = null }) { minutes ->
            editor.editRoutine { it.copy(travelMinutes = minutes) }; dialog = null
        }
    }
}

@Composable
private fun WeekdaySelector(days: Set<DayOfWeek>, enabled: Boolean, onDay: (DayOfWeek) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val labels = listOf("L", "Ma", "Me", "J", "V", "S", "D")
    Row(Modifier.fillMaxWidth()) {
        DayOfWeek.entries.forEachIndexed { index, day ->
            val checked = day in days
            Box(Modifier.weight(1f).heightIn(min = 48.dp)
                .selectable(checked, enabled = enabled, role = Role.Checkbox, onClick = { onDay(day) })
                .semantics { contentDescription = day.getDisplayName(TextStyle.FULL, Locale.FRANCE) },
                contentAlignment = Alignment.Center) {
                Surface(
                    shape = CircleShape,
                    color = if (checked) colors.primary else colors.surfaceVariant,
                    contentColor = if (checked) colors.onPrimary else colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp).widthIn(max = 36.dp).aspectRatio(1f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(labels[index], style = MaterialTheme.typography.labelMedium, maxLines = 1,
                            modifier = Modifier.clearAndSetSemantics {})
                    }
                }
            }
        }
    }
}

@Composable
private fun WalkingPermissionAction(motion: WorkMotionProvider) {
    val available = remember(motion) { motion.walkingFallbackAvailable }
    if (!available) return
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { motion.refreshPermission() }
    val granted by motion.walkingPermission.collectAsStateWithLifecycle()
    if (granted) return
    val context = LocalContext.current
    val activity = LocalActivity.current
    val permission = Manifest.permission.ACTIVITY_RECOGNITION
    var asked by rememberSaveable { mutableStateOf(false) }
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { motion.refreshPermission() }
    Text("L’activité physique aide à détecter plus vite la sortie de la zone.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    TextButton(onClick = {
        if (asked && activity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, permission) } != true) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
        } else {
            asked = true
            grant.launch(permission)
        }
    }) { Text("Autoriser l’activité physique") }
}

@Composable
private fun TripAccessAction(issue: String, app: GoTimeApplication) {
    val context = LocalContext.current
    var rationale by rememberSaveable { mutableStateOf(false) }
    var asked by rememberSaveable(issue) { mutableStateOf(false) }
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { app.routine.reconcile() }
    val precise = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { app.routine.reconcile() }
    val uri = "package:${context.packageName}".toUri()
    FilledTonalButton(onClick = {
        when {
            issue == "Activer la localisation" -> context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            issue.contains("alarmes") -> context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, uri))
            issue.contains("permanence") -> rationale = true
            asked -> context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
            issue.contains("notifications") -> { asked = true; grant.launch(Manifest.permission.POST_NOTIFICATIONS) }
            else -> { asked = true; precise.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) }
        }
    }) { Text(issue) }
    if (rationale) AlertDialog(onDismissRequest = { rationale = false }, title = { Text("Position en arrière-plan") },
        text = { Text("La détection vérifie la zone à l’heure choisie, même quand l’application est fermée.") },
        confirmButton = { TextButton(onClick = {
            rationale = false
            if (asked) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
            else { asked = true; grant.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
        }) { Text("Continuer") } }, dismissButton = { TextButton(onClick = { rationale = false }) { Text("Plus tard") } })
}
