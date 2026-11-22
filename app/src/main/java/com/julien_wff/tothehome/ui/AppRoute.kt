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
import com.julien_wff.tothehome.notifications.WorkRoutineController

@Composable
fun AppRoute(departures: DeparturesViewModel, settings: SettingsViewModel,
    notifications: NotificationController? = null, openBoardRequest: Int = 0, routine: WorkRoutineController? = null) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var settingsPage by rememberSaveable { mutableStateOf("home") }
    val board by departures.state.collectAsStateWithLifecycle()
    val editor by settings.state.collectAsStateWithLifecycle()
    val automation = routine?.state?.collectAsStateWithLifecycle()?.value
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(notifications) {
        notifications?.state?.first { it.ready }
        notifications?.reconcile()
    }
    LaunchedEffect(routine) {
        routine?.state?.first { it.ready || it.error != null }
        routine?.reconcile()
        if (routine?.state?.value?.record?.session != null && routine.missingAccess() == null)
            routine.startService(WorkRoutineController.RESTORE)
    }
    LaunchedEffect(openBoardRequest) {
        if (openBoardRequest != 0) {
            showSettings = false
            settingsPage = "home"
            settings.close()
        }
    }
    val back: () -> Unit = {
        when {
            settingsPage == "location" -> settingsPage = "home"
            settingsPage == "journey" && editor.picker != null -> settings.closePicker()
            settingsPage == "journey" -> { settingsPage = "home"; settings.close() }
            else -> { showSettings = false; settings.close() }
        }
    }
    BackHandler(enabled = showSettings, onBack = back)
    LaunchedEffect(showSettings, board.ready) {
        if (showSettings && settingsPage == "journey" && board.ready && settings.state.value.original == null) settings.open(board.journey)
    }
    LaunchedEffect(editor.saved) {
        if (editor.saved) {
            settingsPage = "home"
            settings.close()
            scope.launch { snackbar.showSnackbar("Trajet enregistré") }
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (showSettings) {
            when {
                settingsPage == "location" && routine != null -> WorkLocationPicker(routine,
                    automation?.record?.routine?.location, back) { location ->
                    routine.saveRoutine { it.copy(location = location) }
                    settingsPage = "home"
                }
                settingsPage == "journey" && editor.original != null ->
                    SettingsScreen(editor, back, settings::openPicker, settings::search, settings::select, settings::save)
                else -> SettingsHome(board.journey, back, {
                    settings.open(board.journey); settingsPage = "journey"
                }, routine, notifications, { settingsPage = "location" })
            }
        } else {
            DeparturesRoute(departures) {
                settings.open(board.journey)
                settingsPage = "home"
                showSettings = true
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
    }
}
