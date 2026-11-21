package com.julien_wff.tothehome.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import com.julien_wff.tothehome.notifications.NotificationController

@Composable
fun AppRoute(departures: DeparturesViewModel, settings: SettingsViewModel,
    notifications: NotificationController? = null, openBoardRequest: Int = 0) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val board by departures.state.collectAsStateWithLifecycle()
    val editor by settings.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(notifications) {
        notifications?.state?.first { it.ready }
        notifications?.reconcile()
    }
    LaunchedEffect(openBoardRequest) {
        if (openBoardRequest != 0) {
            showSettings = false
            settings.close()
        }
    }
    val back: () -> Unit = {
        if (editor.picker != null) settings.closePicker() else {
            showSettings = false
            settings.close()
        }
    }
    BackHandler(enabled = showSettings, onBack = back)
    LaunchedEffect(showSettings, board.ready) {
        if (showSettings && board.ready && settings.state.value.original == null) settings.open(board.journey)
    }
    LaunchedEffect(editor.saved) {
        if (editor.saved) {
            showSettings = false
            settings.close()
            scope.launch { snackbar.showSnackbar("Trajet enregistré") }
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (showSettings && editor.original != null) {
            SettingsScreen(editor, back, settings::openPicker, settings::search, settings::select, settings::save) {
                notifications?.let { NotificationSettingsSection(it) }
            }
        } else {
            DeparturesRoute(departures) {
                settings.open(board.journey)
                showSettings = true
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
    }
}
