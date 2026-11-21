package com.julien_wff.tothehome.ui

import android.Manifest
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.julien_wff.tothehome.domain.NotificationStyle
import com.julien_wff.tothehome.notifications.NotificationController
import com.julien_wff.tothehome.notifications.NotificationSettingsState

@Composable
fun NotificationSettingsSection(controller: NotificationController) {
    val state by controller.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        controller.reconcile()
        if (granted) controller.setEnabled(true)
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
            else controller.setEnabled(true)
        },
        onStyle = controller::setStyle,
        onSystemSettings = openSettings,
        onRetry = controller::load,
    )
}

@Composable
internal fun NotificationSettingsContent(
    state: NotificationSettingsState,
    onEnabled: (Boolean) -> Unit,
    onStyle: (NotificationStyle) -> Unit,
    onSystemSettings: (Boolean) -> Unit,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val editable = state.ready && !state.saving
    Column {
        HorizontalDivider(color = colors.outlineVariant)
        Spacer(Modifier.height(28.dp))
        Text("Notifications de départ", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(8.dp))
        Text("Suivez votre trajet sans garder l'application ouverte.",
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .toggleable(value = state.enabled, enabled = editable, role = Role.Switch, onValueChange = onEnabled)
            .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Suivre les prochains départs", style = MaterialTheme.typography.bodyLarge)
                Text(if (state.enabled) "Actif jusqu'à l'arrêt du suivi ou au redémarrage"
                    else "Désactivé", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Spacer(Modifier.width(16.dp))
            Switch(checked = state.enabled, onCheckedChange = null, enabled = editable)
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.selectableGroup()) {
            NotificationStyle.entries.forEach { style ->
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp)
                    .selectable(selected = state.style == style, enabled = editable,
                        role = Role.RadioButton, onClick = { onStyle(style) })
                    .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = state.style == style, onClick = null, enabled = editable)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(if (style == NotificationStyle.LiveUpdate) "Native · Now Bar" else "Personnalisée",
                            style = MaterialTheme.typography.bodyLarge)
                        Text(if (style == NotificationStyle.LiveUpdate) "Compte à rebours dans la Now Bar si disponible"
                            else "Vue détaillée aux couleurs de l'application, sans Now Bar",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        if (state.ready && !state.allowed) {
            TextButton(onClick = { onSystemSettings(false) }, contentPadding = PaddingValues(vertical = 8.dp)) {
                Text("Autorisations de notification")
            }
        } else if (state.ready && state.style == NotificationStyle.LiveUpdate) {
            TextButton(onClick = { onSystemSettings(true) }, contentPadding = PaddingValues(vertical = 8.dp)) {
                Text(if (state.promotionAllowed) "Réglages des notifications en direct"
                    else "Autoriser les notifications en direct")
            }
        }
        state.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error)
            if (!state.ready) TextButton(onClick = onRetry) { Text("Réessayer") }
        }
        Spacer(Modifier.height(12.dp))
        Text("Ces réglages s'appliquent immédiatement au trajet enregistré.",
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}
