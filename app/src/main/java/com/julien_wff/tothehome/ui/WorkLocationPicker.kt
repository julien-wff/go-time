package com.julien_wff.tothehome.ui

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.GoogleMap
import com.google.android.libraries.places.widget.PlaceAutocomplete
import com.julien_wff.tothehome.BuildConfig
import com.julien_wff.tothehome.R
import com.julien_wff.tothehome.domain.WorkLocation
import com.julien_wff.tothehome.domain.WorkRadii
import com.julien_wff.tothehome.notifications.WorkRoutineController
import java.time.Instant
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkLocationPicker(controller: WorkRoutineController, initial: WorkLocation?, onBack: () -> Unit,
    onSave: (WorkLocation) -> Unit) =
    WorkLocationPicker(controller, initial, onBack, initial?.placeId, initial?.radiusMeters ?: 150, onSave)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkLocationPicker(controller: WorkRoutineController, initial: WorkLocation?, onBack: () -> Unit,
    initialPlaceId: String?, initialRadius: Int,
    onSave: (WorkLocation) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var latitude by rememberSaveable { mutableDoubleStateOf(initial?.takeUnless { it.expired(Instant.now()) }?.latitude ?: 48.8566) }
    var longitude by rememberSaveable { mutableDoubleStateOf(initial?.takeUnless { it.expired(Instant.now()) }?.longitude ?: 2.3522) }
    var radius by rememberSaveable { mutableIntStateOf(WorkRadii.minBy {
        abs(it - initialRadius) }) }
    var chosen by rememberSaveable { mutableStateOf(initial != null && !initial.expired(Instant.now())) }
    var placeId by rememberSaveable { mutableStateOf(initial?.placeId) }
    var fetchedAt by rememberSaveable { mutableStateOf(initial?.fetchedAt?.toString()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun select(location: WorkLocation) {
        latitude = location.latitude; longitude = location.longitude
        placeId = location.placeId; fetchedAt = location.fetchedAt?.toString(); chosen = true
    }
    val search = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val prediction = PlaceAutocomplete.getPredictionFromIntent(data)
            if (prediction != null) scope.launch {
                busy = true; error = null
                try { select(controller.places.location(prediction.placeId, radius, PlaceAutocomplete.getSessionTokenFromIntent(data))) }
                catch (e: kotlinx.coroutines.CancellationException) {
                    if (e is kotlinx.coroutines.TimeoutCancellationException) error = "Recherche trop longue. Vérifiez votre connexion et réessayez."
                    else throw e
                }
                catch (_: Exception) { error = "Lieu indisponible. Réessayez ou choisissez un point sur la carte." }
                finally { busy = false }
            }
        } else if (result.resultCode != Activity.RESULT_CANCELED) error = "Recherche indisponible. Vérifiez votre connexion et réessayez."
    }
    fun useCurrentLocation() {
        scope.launch {
            busy = true; error = null
            try {
                val fix = controller.locations.current(highAccuracy = true)
                if (fix == null) error = "Position indisponible. Activez la localisation ou utilisez la recherche."
                else select(WorkLocation(fix.latitude, fix.longitude, radius))
            } finally { busy = false }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (controller.locations.precise) useCurrentLocation()
        else error = "La position précise est nécessaire pour utiliser votre position actuelle."
    }
    LaunchedEffect(Unit) {
        val reference = initialPlaceId
        if (reference != null && (initial == null || initial.needsRefresh(Instant.now()))) {
            busy = true
            try { select(controller.places.location(reference, radius)) }
            catch (e: kotlinx.coroutines.CancellationException) {
                if (e is kotlinx.coroutines.TimeoutCancellationException)
                    error = "Actualisation trop longue. Vérifiez votre connexion et réessayez."
                else throw e
            }
            catch (_: Exception) { error = "Actualisation du lieu impossible. Choisissez un point ou réessayez." }
            finally { busy = false }
        }
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background, contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { TopAppBar(title = { Text("Zone de départ") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), "Retour") }
        }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)) }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            if (BuildConfig.GOOGLE_MAPS_API_KEY.isBlank()) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.Center) {
                    Text("Carte indisponible", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("La carte n’est pas configurée dans cette version.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                OutlinedButton(onClick = {
                    if (controller.places.initialize()) search.launch(PlaceAutocomplete.IntentBuilder().build(context))
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Text("Rechercher une adresse ou un lieu")
                }
                Box(Modifier.fillMaxWidth().weight(1f).heightIn(min = 160.dp)) {
                    NativeWorkMap(latitude, longitude, chosen, radius) { point ->
                        select(WorkLocation(point.latitude, point.longitude, radius))
                    }
                    FilledTonalButton(onClick = {
                        if (controller.locations.precise) useCurrentLocation()
                        else permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                    }, enabled = !busy, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) { Text("Ma position") }
                    if (busy) CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp)) {
                WorkRadiusPicker(radius, !busy && BuildConfig.GOOGLE_MAPS_API_KEY.isNotBlank()) { radius = it }
                Spacer(Modifier.height(16.dp))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Button(onClick = { onSave(WorkLocation(latitude, longitude, radius, placeId, fetchedAt?.let(Instant::parse))) },
                    enabled = chosen && !busy && BuildConfig.GOOGLE_MAPS_API_KEY.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Text("Choisir ce lieu")
                }
            }
        }
    }
}

@Composable
internal fun WorkRadiusPicker(radius: Int, enabled: Boolean = true, onRadius: (Int) -> Unit) {
    val index = WorkRadii.indices.minBy { abs(WorkRadii[it] - radius) }
    val sliderState = rememberSliderState(index.toFloat(), WorkRadii.size - 2, 0f..WorkRadii.lastIndex.toFloat())
    sliderState.value = index.toFloat()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Rayon", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("$radius m", style = MaterialTheme.typography.titleMedium)
        }
        Slider(sliderState, { onRadius(WorkRadii[it.roundToInt()]) }, enabled = enabled,
            modifier = Modifier.semantics {
                contentDescription = "Rayon de la zone de départ"
                stateDescription = "$radius mètres"
            })
    }
}

@Composable
private fun NativeWorkMap(latitude: Double, longitude: Double, chosen: Boolean, radius: Int, onSelect: (LatLng) -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val radiusStroke = with(LocalDensity.current) { 2.dp.toPx() }
    val owner = LocalLifecycleOwner.current
    val view = remember { MapView(context).apply { onCreate(null) } }
    var map by remember { mutableStateOf<GoogleMap?>(null) }
    val selection by rememberUpdatedState(onSelect)
    DisposableEffect(view, owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        view.getMapAsync { google ->
            google.uiSettings.isMapToolbarEnabled = false
            google.setOnMapClickListener { selection(it) }
            google.setOnPoiClickListener { selection(it.latLng) }
            google.setOnMarkerDragListener(object : GoogleMap.OnMarkerDragListener {
                override fun onMarkerDragStart(marker: com.google.android.gms.maps.model.Marker) = Unit
                override fun onMarkerDrag(marker: com.google.android.gms.maps.model.Marker) = Unit
                override fun onMarkerDragEnd(marker: com.google.android.gms.maps.model.Marker) { selection(marker.position) }
            })
            map = google
        }
        onDispose {
            owner.lifecycle.removeObserver(observer)
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onPause()
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStop()
            view.onDestroy()
        }
    }
    LaunchedEffect(map, latitude, longitude, radius, chosen, dark, radiusStroke) {
        map?.let { google ->
            val point = LatLng(latitude, longitude)
            google.clear()
            if (chosen) {
                google.addMarker(MarkerOptions().position(point).draggable(true).title("Zone de départ"))
                // Map tiles can stay light even when the surrounding app is dark.
                if (dark) {
                    google.addCircle(CircleOptions().center(point).radius(radius.toDouble())
                        .strokeColor(0xFF193E30.toInt()).strokeWidth(radiusStroke * 2f))
                }
                google.addCircle(CircleOptions().center(point).radius(radius.toDouble())
                    .strokeColor(if (dark) 0xFFD6ECA2.toInt() else 0xFF193E30.toInt()).strokeWidth(radiusStroke)
                    .fillColor(if (dark) 0x52D6ECA2 else 0x23193E30).zIndex(1f))
            }
            val zoom = if (chosen) 16f - kotlin.math.log2(radius / 150.0).toFloat() else 12f
            google.moveCamera(CameraUpdateFactory.newLatLngZoom(point, zoom))
        }
    }
    AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
}
