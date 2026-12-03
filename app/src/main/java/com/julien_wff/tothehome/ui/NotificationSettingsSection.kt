package com.julien_wff.tothehome.ui

import android.Manifest
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.julien_wff.tothehome.notifications.NotificationController
import com.julien_wff.tothehome.notifications.NotificationSettingsState
import com.julien_wff.tothehome.domain.WorkSession

@Composable
fun NotificationSettingsSection(controller: NotificationController, showAccessAction: Boolean = true,
    activeSession: WorkSession? = null, tripId: String? = null, tripScoped: Boolean = false,
    trackedTrip: String? = null) {
    val state by controller.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        controller.reconcile()
        if (granted && (!tripScoped || tripId != null)) controller.setEnabled(true, tripId)
    }
    LaunchedEffect(state.ready) { if (state.ready) controller.reconcile() }
    val openSettings: (Boolean) -> Unit = { promotion ->
        val intent = Intent(if (promotion) Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS
            else Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        val fallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(fallback)
        }
    }
    NotificationSettingsContent(state,
        onEnabled = { enabled ->
            if (!enabled) controller.setEnabled(false)
            else if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else if (!controller.canNotify()) openSettings(false)
            else controller.setEnabled(true, tripId)
        },
        onSystemSettings = openSettings,
        onRetry = controller::load,
        showAccessAction = showAccessAction,
        activeSession = activeSession,
        onStop = controller::stop,
        onLeaveByCountdown = controller::setLeaveByCountdownEnabled,
        canStart = !tripScoped || tripId != null,
        trackedTrip = trackedTrip,
    )
}

@Composable
internal fun NotificationSettingsContent(
    state: NotificationSettingsState,
    onEnabled: (Boolean) -> Unit,
    onSystemSettings: (Boolean) -> Unit,
    onRetry: () -> Unit,
    showAccessAction: Boolean = true,
    activeSession: WorkSession? = null,
    onStop: () -> Unit = {},
    onLeaveByCountdown: (Boolean) -> Unit = {},
    canStart: Boolean = true,
    trackedTrip: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val editable = state.ready && !state.saving
    Column {
        SettingsHeading("Notifications")
        Spacer(Modifier.height(8.dp))
        if (activeSession != null) {
            ActiveRoutineSession(activeSession, trackedTrip, onStop)
        } else if (trackedTrip != null && state.enabled) {
            Surface(color = colors.primaryContainer, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Suivi en cours", style = MaterialTheme.typography.titleMedium)
                    Text(trackedTrip, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onStop) { Text("Arrêter le suivi") }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth()
                .toggleable(value = state.enabled, enabled = editable && (canStart || state.enabled), role = Role.Switch, onValueChange = onEnabled)
                .padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Suivre les prochains départs", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.width(16.dp))
                Switch(checked = state.enabled, onCheckedChange = null, enabled = editable && (canStart || state.enabled))
            }
            if (state.ready && !state.allowed) {
                if (showAccessAction) SettingsAccessAction("Notifications bloquées", "Autoriser les notifications", editable) {
                    onSystemSettings(false)
                }
            } else if (state.ready && !state.promotionAllowed) {
                SettingsAccessAction("Notifications en direct non autorisées", "Autoriser les notifications en direct", editable) {
                    onSystemSettings(true)
                }
            } else if (state.ready) {
                SettingsRow("Notifications en direct", "Autorisées", editable) { onSystemSettings(true) }
            }
        }
        Row(Modifier.fillMaxWidth()
            .toggleable(value = state.leaveByCountdownEnabled, enabled = editable,
                role = Role.Switch, onValueChange = onLeaveByCountdown)
            .padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Compte à rebours avant de partir", style = MaterialTheme.typography.bodyLarge)
                Text("Dans la zone de départ, afficher le temps avant de partir.",
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Spacer(Modifier.width(16.dp))
            Switch(checked = state.leaveByCountdownEnabled, onCheckedChange = null, enabled = editable)
        }
        state.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error)
            if (!state.ready) TextButton(onClick = onRetry) { Text("Réessayer") }
        }
    }
}
