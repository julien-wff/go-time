package com.julien_wff.tothehome.notifications

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.julien_wff.tothehome.domain.NotificationPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class NotificationSettingsState(
    val ready: Boolean = false,
    val enabled: Boolean = false,
    val leaveByCountdownEnabled: Boolean = false,
    val allowed: Boolean = false,
    val promotionAllowed: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val tripId: String? = null,
)

class NotificationController @JvmOverloads constructor(
    private val context: Context,
    private val preferences: NotificationPreferencesRepository,
    private val scope: CoroutineScope,
    private val onStopped: () -> Unit = {},
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val bootCount get() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)
    private val mutableState = MutableStateFlow(NotificationSettingsState())
    val state = mutableState.asStateFlow()
    private var readJob: Job? = null
    private var sessionGeneration = 0L
    private var pendingSaves = 0
    private val writes = Mutex()

    init { load() }

    fun load() {
        if (readJob?.isActive == true) return
        readJob = scope.launch {
            try {
                preferences.preferences.collect { saved ->
                    mutableState.value = mutableState.value.copy(
                        ready = true, enabled = if (pendingSaves == 0) saved.isEnabled(bootCount) else mutableState.value.enabled,
                        leaveByCountdownEnabled = saved.leaveByCountdownEnabled,
                        tripId = saved.tripId,
                        allowed = canNotify(), promotionAllowed = manager.canPostPromotedNotifications(),
                        error = if (mutableState.value.ready) mutableState.value.error else null,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.value = mutableState.value.copy(ready = false,
                    error = "Impossible de charger les réglages de notification. Réessayez.")
            }
        }
    }

    fun canNotify(): Boolean =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(DepartureNotifications.CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE

    fun reconcile() {
        val allowed = canNotify()
        mutableState.value = mutableState.value.copy(allowed = allowed,
            promotionAllowed = manager.canPostPromotedNotifications())
        if (mutableState.value.ready && mutableState.value.enabled) {
            if (allowed) startService() else setEnabled(false)
        }
    }

    fun setEnabled(enabled: Boolean, tripId: String? = null) {
        if (!mutableState.value.ready || mutableState.value.saving) return
        if (!enabled) {
            stop()
            return
        }
        if (!canNotify()) {
            reconcile()
            return
        }
        val generation = ++sessionGeneration
        save {
            if (tripId == null) preferences.setEnabledBootCount(bootCount)
            else preferences.setTrackedTrip(bootCount, tripId)
            if (generation != sessionGeneration) return@save
            mutableState.value = mutableState.value.copy(enabled = true, tripId = tripId)
            startService()
        }
    }

    fun setLeaveByCountdownEnabled(enabled: Boolean) {
        if (!mutableState.value.ready || mutableState.value.saving) return
        save { preferences.setLeaveByCountdownEnabled(enabled) }
    }

    // A dismissal/Stop must stop execution even if storage is temporarily unavailable.
    fun stop() {
        sessionGeneration++
        onStopped()
        stopService()
        mutableState.value = mutableState.value.copy(enabled = false, tripId = null)
        save { preferences.setEnabledBootCount(null) }
    }

    private fun startService() {
        try {
            context.startForegroundService(Intent(context, DepartureNotificationService::class.java))
        } catch (_: RuntimeException) {
            stop()
            mutableState.value = mutableState.value.copy(
                error = "Impossible de démarrer le suivi. Réactivez-le depuis les paramètres.")
        }
    }

    private fun stopService() {
        context.stopService(Intent(context, DepartureNotificationService::class.java))
        manager.cancel(DepartureNotifications.NOTIFICATION_ID)
    }

    private fun save(block: suspend () -> Unit) {
        pendingSaves++
        mutableState.value = mutableState.value.copy(saving = true, error = null)
        scope.launch {
            try {
                writes.withLock { block() }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.value = mutableState.value.copy(error = "Impossible d'enregistrer ce réglage. Réessayez.")
            } finally {
                pendingSaves--
                mutableState.value = mutableState.value.copy(saving = pendingSaves != 0)
            }
        }
    }
}
