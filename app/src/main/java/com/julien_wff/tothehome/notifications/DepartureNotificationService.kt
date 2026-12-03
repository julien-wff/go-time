package com.julien_wff.tothehome.notifications

import android.app.Service
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.julien_wff.tothehome.ToTheHomeApplication
import com.julien_wff.tothehome.domain.*
import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.coroutines.resume

class DepartureNotificationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as ToTheHomeApplication
    private val renderer by lazy { DepartureNotifications(this) }
    private var monitoring: Job? = null
    private var lifecycle: Job? = null
    private var lastPresentation: Triple<DepartureNotificationContent, Boolean, Boolean>? = null
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val ambient = MutableStateFlow(false)
    private val presentationRevision = MutableStateFlow(0)
    private var lastLocationElapsed = 0L
    private val presentationChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            lastPresentation = null
            ambient.value = !getSystemService(PowerManager::class.java).isInteractive
            presentationRevision.value++
            if (intent?.action == Intent.ACTION_SCREEN_ON) scope.launch {
                // Keyguard may still be transitioning when the display wakes.
                delay(300)
                presentationRevision.value++
            }
            if (intent?.action == LocationManager.PROVIDERS_CHANGED_ACTION) app.routine.reconcile()
        }
    }

    override fun onCreate() {
        super.onCreate()
        renderer.createChannel()
        ambient.value = !getSystemService(PowerManager::class.java).isInteractive
        // USER_PRESENT can come from SystemUI; NOT_EXPORTED silently drops it.
        // This filter contains only protected system broadcasts.
        registerReceiver(presentationChanges, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
        }, RECEIVER_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val at = intent?.getLongExtra("checkAt", 0)?.takeIf { it != 0L }?.let(Instant::ofEpochMilli)
        val checkTrip = intent?.getStringExtra("checkTrip")
        if (intent?.action == DepartureNotifications.ACTION_STOP) {
            app.notifications.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        if (lifecycle?.isActive == true) {
            if (at != null) scope.launch { app.routine.skipTripCheck(at) }
            if (app.notifications.state.value.enabled && app.routine.state.value.record.session != null) {
                lifecycle?.cancel(); monitoring?.cancel(); monitoring = null
                app.routine.clearSession()
            } else return START_STICKY
        }
        startForeground(DepartureNotifications.NOTIFICATION_ID,
            renderer.checking(automatic = intent?.action == WorkRoutineController.CHECK ||
                intent?.action == WorkRoutineController.RESTORE),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        lifecycle = scope.launch {
            try {
                val notifications = app.notifications
                val routine = app.routine
                notifications.state.first { it.ready && !it.saving || it.error != null }
                routine.state.first { it.ready || it.error != null }
                if (notifications.state.value.enabled) {
                    if (at != null) routine.skipTripCheck(at)
                    if (routine.state.value.record.session != null) routine.clearSession()
                    startDepartureUpdates()
                    awaitCancellation()
                }
                if (routine.missingAccess() != null) { stopSelf(); return@launch }
                startForeground(DepartureNotifications.NOTIFICATION_ID, renderer.checking(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
                val restored = routine.state.value.record.session
                if (restored != null && at != null) routine.skipTripCheck(at)
                val session = restored ?: if (intent?.action == WorkRoutineController.CHECK)
                    routine.checkpointTrips(at, checkTrip) else null
                if (session == null) { stopSelf(); return@launch }
                val published = withTimeoutOrNull(5_000) {
                    routine.state.first { it.record.session?.id == session.id || it.error != null }
                }
                if (published?.record?.session?.id != session.id) { stopSelf(); return@launch }
                runAutomatic(session, confirmed = restored == null && (at != null || checkTrip != null))
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                app.routine.outcome("Suivi interrompu. Vérifiez la localisation et réessayez.")
                app.notifications.stop()
                stopSelf()
            }
        }
        return START_STICKY
    }

    private suspend fun runAutomatic(saved: WorkSession, confirmed: Boolean) {
        val routine = app.routine
        val locations = routine.locations
        var session = saved
        if (session.location.expired(Instant.now())) {
            routine.outcome("Lieu à actualiser : ouvrez la carte avec une connexion.")
            app.notifications.stop(); return
        }
        val remaining = session.remainingMillis(Instant.now(), SystemClock.elapsedRealtime(), routine.bootCount)
        if (remaining != null && remaining <= 0) { app.notifications.stop(); return }
        routine.scheduleExpiry(session)
        var fix = if (confirmed) null else locations.current(timeoutMillis = 10_000)
        if (!confirmed && (fix == null || locations.presence(fix, session.location) == WorkPresence.Uncertain))
            fix = locations.current(highAccuracy = true, timeoutMillis = 20_000,
                maxAccuracyMeters = session.location.radiusMeters / 2f)
        if (session.remainingMillis(Instant.now(), SystemClock.elapsedRealtime(), routine.bootCount)?.let { it <= 0 } == true) {
            app.notifications.stop(); return
        }
        val presence = if (confirmed) WorkPresence.Inside else
            fix?.let { locations.presence(it, session.location) } ?: WorkPresence.Uncertain
        if (session.phase == WorkPhase.Checking && presence != WorkPresence.Inside) {
            routine.outcome(if (presence == WorkPresence.Outside) "Absent de la zone de départ."
                else "Position non confirmée : suivi ignoré aujourd'hui.")
            app.notifications.stop(); return
        }
        lastLocationElapsed = SystemClock.elapsedRealtime()
        session = when {
            presence == WorkPresence.Inside -> session.copy(phase = WorkPhase.AtWork, exitAt = null,
                deadline = null, deadlineElapsed = null, bootCount = routine.bootCount)
            session.phase == WorkPhase.AtWork && presence == WorkPresence.Outside -> walking(session, Instant.now())
            remaining != null -> session.copy(deadlineElapsed = SystemClock.elapsedRealtime() + remaining, bootCount = routine.bootCount)
            else -> session
        }
        if (!routine.changeSession(session)) { stopSelf(); return }
        routine.outcome("Présence confirmée dans la zone de départ.")
        startDepartureUpdates()
        val confirmation = WorkExitConfirmation()
        var nextAccuracyBurst = 0L
        locations.updates().collect { location ->
            lastLocationElapsed = SystemClock.elapsedRealtime()
            if (session.remainingMillis(Instant.now(), SystemClock.elapsedRealtime(), routine.bootCount)?.let { it <= 0 } == true) {
                app.notifications.stop(); throw CancellationException("Walk timer expired")
            }
            if (routine.missingAccess() != null || routine.state.value.record.session == null) {
                app.notifications.stop(); throw CancellationException("Automatic monitoring stopped")
            }
            when (val currentPresence = locations.presence(location, session.location)) {
                WorkPresence.Inside -> {
                    confirmation.accept(currentPresence, sampleTime(location))
                    if (session.phase == WorkPhase.Walking) {
                        session = session.copy(phase = WorkPhase.AtWork, exitAt = null, deadline = null, deadlineElapsed = null)
                        if (!routine.changeSession(session)) { stopSelf(); return@collect }
                    }
                }
                WorkPresence.Outside -> if (session.phase == WorkPhase.AtWork) {
                    var exitedAt = confirmation.accept(currentPresence, sampleTime(location))
                    if (exitedAt == null && SystemClock.elapsedRealtime() >= nextAccuracyBurst) withTimeoutOrNull(30_000) {
                        // A poor signal must not turn bounded confirmation bursts into continuous GPS.
                        nextAccuracyBurst = SystemClock.elapsedRealtime() + 120_000
                        locations.updates(highAccuracy = true).first { precise ->
                            lastLocationElapsed = SystemClock.elapsedRealtime()
                            val precisePresence = locations.presence(precise, session.location)
                            exitedAt = confirmation.accept(precisePresence, sampleTime(precise))
                            precisePresence == WorkPresence.Inside || exitedAt != null
                        }
                    }
                    exitedAt?.let {
                        session = walking(session, it)
                        if (!routine.changeSession(session)) stopSelf()
                    }
                }
                WorkPresence.Uncertain -> confirmation.accept(currentPresence, sampleTime(location))
            }
        }
        app.notifications.stop()
    }

    private fun sampleTime(location: Location): Instant = Instant.now().minusNanos(
        (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos).coerceAtLeast(0))

    private fun walking(session: WorkSession, exit: Instant): WorkSession {
        val deadline = exit.plusSeconds(session.travelMinutes * 60L)
        return session.copy(phase = WorkPhase.Walking, exitAt = exit, deadline = deadline,
            deadlineElapsed = SystemClock.elapsedRealtime() + deadline.toEpochMilli() - System.currentTimeMillis(),
            bootCount = app.routine.bootCount)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun startDepartureUpdates() {
        if (monitoring?.isActive == true) return
        monitoring = scope.launch {
            var presented = false
            val route = combine(app.trips.library, app.notifications.state, app.routine.state) { library, manual, automatic ->
                val id = if (manual.enabled) manual.tripId else automatic.record.session?.tripId
                if (manual.enabled || automatic.record.session != null) {
                    if (id == null) library.lastViewed else library.trip(id)
                } else null
            }.distinctUntilChangedBy { it?.let { trip -> trip.id to trip.journey } }
            val boards = route.flatMapLatest { trip ->
                if (trip == null) flowOf(null) else app.departures.observe(trip.journey).map { trip.id to it }
            }
            combine(boards, app.notifications.state, app.routine.state, ambient, presentationRevision) {
                board, settings, routine, ambient, _ ->
                val travelMinutes = routine.record.session?.takeIf {
                    settings.leaveByCountdownEnabled && it.phase == WorkPhase.AtWork
                }?.travelMinutes
                Pair(Triple(board, settings, ambient), travelMinutes)
            }.collectLatest { (presentationState, travelMinutes) ->
                val (trackedBoard, settings, ambient) = presentationState
                if (trackedBoard == null) { stopSelf(); return@collectLatest }
                val (tripId, board) = trackedBoard
                if (!presented && board.refreshing && board.updatedAt == null && board.error == null) {
                    return@collectLatest
                }
                while (currentCoroutineContext().isActive) {
                    val automatic = app.routine.state.value.record.session != null
                    if ((!settings.enabled && !automatic) || !app.notifications.canNotify()) {
                        if (settings.enabled || automatic) app.notifications.stop()
                        stopSelf(); return@collectLatest
                    }
                    val now = Instant.now()
                    val remaining = app.routine.state.value.record.session?.remainingMillis(now,
                        SystemClock.elapsedRealtime(), app.routine.bootCount)
                    if (remaining != null && remaining <= 0) { app.notifications.stop(); return@collectLatest }
                    app.departures.refresh(board.journey)
                    var content = DepartureNotificationContent.from(board, now, travelMinutes)
                    if (automatic && lastLocationElapsed != 0L && SystemClock.elapsedRealtime() - lastLocationElapsed > 120_000) {
                        content = content.copy(message = listOfNotNull(content.message,
                            "Position indisponible · Vérification de la sortie en attente").joinToString("\n"))
                    }
                    val locked = ambient || keyguard.isKeyguardLocked
                    val presentation = Triple(content, ambient, locked)
                    if (presentation != lastPresentation) {
                        try {
                            val notification = renderer.build(content, ambient, locked, tripId)
                            if (presented) {
                                getSystemService(NotificationManager::class.java)
                                    .notify(DepartureNotifications.NOTIFICATION_ID, notification)
                            } else {
                                val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                                    (if (automatic) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
                                startForeground(DepartureNotifications.NOTIFICATION_ID, notification, type)
                                presented = true
                            }
                            lastPresentation = presentation
                        } catch (_: SecurityException) { app.notifications.stop(); return@collectLatest }
                    }
                    val next = nextNotificationChange(board, now, travelMinutes)
                    awaitNotificationChange(minOf((next.toEpochMilli() - now.toEpochMilli()).coerceAtLeast(1),
                        remaining ?: Long.MAX_VALUE), ambient)
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        monitoring = null
        lifecycle = null
        lastPresentation = null
        unregisterReceiver(presentationChanges)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

internal suspend fun Context.awaitNotificationChange(waitMillis: Long, ambient: Boolean) {
    if (!ambient) {
        delay(waitMillis)
        return
    }
    // A coroutine delay cannot wake a sleeping CPU to update AOD's minute text.
    val alarms = getSystemService(AlarmManager::class.java)
    suspendCancellableCoroutine<Unit> { continuation ->
        val listener = AlarmManager.OnAlarmListener { continuation.resume(Unit) }
        alarms.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + waitMillis, "departure-notification-update", listener,
            Handler(Looper.getMainLooper()))
        continuation.invokeOnCancellation { alarms.cancel(listener) }
    }
}

internal fun nextNotificationChange(board: DepartureBoardState, now: Instant,
    leaveByTravelMinutes: Int? = null): Instant {
    val candidates = mutableListOf(now.plusSeconds(60))
    board.nextRefreshAt?.let(candidates::add)
    for (row in board.departures) {
        candidates += row.time
        val countdownTime = notificationCountdownTime(row.time, leaveByTravelMinutes)
        candidates += countdownTime
        row.recorded?.let { candidates += it.plusSeconds(181); candidates += it.minusSeconds(60) }
        row.validUntil?.let { candidates += it.plusMillis(1) }
        if (countdownTime.isAfter(now)) {
            val minutes = kotlin.math.ceil((countdownTime.toEpochMilli() - now.toEpochMilli()) / 60_000.0).toLong()
            candidates += countdownTime.minusSeconds((minutes - 1) * 60)
        }
    }
    return candidates.filter { it.isAfter(now) }.minOrNull()!!
}
