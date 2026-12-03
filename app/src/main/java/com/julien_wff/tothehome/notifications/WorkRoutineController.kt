package com.julien_wff.tothehome.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import com.julien_wff.tothehome.ToTheHomeApplication
import com.julien_wff.tothehome.data.WorkLocationProvider
import com.julien_wff.tothehome.data.WorkPlaces
import com.julien_wff.tothehome.data.TripsStore
import com.julien_wff.tothehome.data.hasDetection
import com.julien_wff.tothehome.domain.*
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

data class WorkRoutineState(
    val ready: Boolean = false,
    val record: RoutineRecord = RoutineRecord(),
    val saving: Boolean = false,
    val issue: String? = null,
    val error: String? = null,
    val nextCheck: Instant? = null,
    val starting: Boolean = false,
)

class WorkRoutineController(
    private val context: Context,
    private val repository: WorkRoutineRepository,
    private val notifications: NotificationController,
    private val scope: CoroutineScope,
    private val trips: TripsStore? = null,
) {
    companion object {
        const val CHECK = "com.julien_wff.tothehome.CHECK_WORK"
        const val EXPIRE = "com.julien_wff.tothehome.EXPIRE_WORK"
        const val RESTORE = "com.julien_wff.tothehome.RESTORE_WORK"
    }

    val locations = WorkLocationProvider(context)
    val places = WorkPlaces(context)
    val addresses = com.julien_wff.tothehome.data.WorkAddressGeocoder(context)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val tripAlarm = trips?.let { TripCheckAlarm(context, it) }
    private val mutableState = MutableStateFlow(WorkRoutineState())
    val state = mutableState.asStateFlow()
    private val writes = Mutex()
    private var generation = 0L
    private var stoppingSession = false
    val bootCount get() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)

    init {
        if (trips != null) scope.launch {
            try {
                trips.library.map { library -> library.trips.map { Triple(it.id, it.routine, it.handledDate) } }
                    .distinctUntilChanged().collect { reconcile() }
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { /* The routine observer exposes storage failures. */ }
        }
        scope.launch {
            // The application owns mutually referring lazy controllers; finish construction before observing cached data.
            kotlinx.coroutines.yield()
            try {
                repository.records.collect { record ->
                    if (record.routine.location?.expired(Instant.now()) == true || record.session?.location?.expired(Instant.now()) == true) {
                        writes.withLock { repository.update { saved ->
                            saved.copy(routine = if (saved.routine.location?.expired(Instant.now()) == true)
                                saved.routine.copy(location = null) else saved.routine,
                                session = saved.session?.takeUnless { it.location.expired(Instant.now()) })
                        } }
                        return@collect
                    }
                    mutableState.value = mutableState.value.copy(ready = true,
                        record = if (stoppingSession) record.copy(session = null) else record)
                    reconcile()
                }
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                mutableState.value = mutableState.value.copy(error = "Impossible de charger le départ automatique. Rouvrez les paramètres.")
            }
        }
    }

    fun missingAccess(): String? = when {
        !notifications.canNotify() -> "Autoriser les notifications"
        !locations.precise -> "Autoriser la position précise"
        !locations.background -> "Autoriser la position en permanence"
        !locations.enabled -> "Activer la localisation"
        !alarms.canScheduleExactAlarms() -> "Autoriser les alarmes et rappels"
        else -> null
    }

    fun reconcile(resetAlarm: Boolean = false) {
        if (!state.value.ready) return
        val record = state.value.record
        val issue = missingAccess() ?: if (record.routine.location == null && record.routine.placeId == null) "Choisir une zone de départ" else null
        val next = if (record.routine.enabled && record.routine.days.isNotEmpty() && issue == null)
            nextWorkCheck(record.routine.checkTime, Instant.now(), record.handledDate, record.routine.days) else null
        mutableState.value = state.value.copy(issue = issue, nextCheck = next)
        if (tripAlarm != null) scope.launch {
            try { tripAlarm.reconcile(missingAccess() == null, resetAlarm) }
            catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                mutableState.value = state.value.copy(error = "Impossible de programmer la prochaine vérification.")
            }
        }
        else alarms.cancel(pending(CHECK))
        if (tripAlarm == null && next != null) {
            try { alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), pending(CHECK)) }
            catch (_: SecurityException) { mutableState.value = state.value.copy(issue = "Autoriser les alarmes et rappels", nextCheck = null) }
        }
        if (record.session != null && (!record.routine.enabled || missingAccess() != null)) notifications.stop()
    }

    fun saveRoutine(transform: (WorkRoutine) -> WorkRoutine) {
        if (!state.value.ready || state.value.saving) return
        val before = state.value.record.routine
        val draft = transform(before)
        val changed = if (draft.location != before.location) draft.copy(placeId = draft.location?.placeId,
            radiusMeters = draft.location?.radiusMeters ?: before.radiusMeters) else draft
        mutableState.value = state.value.copy(saving = true, error = null)
        scope.launch {
            try {
                writes.withLock { repository.update { it.copy(routine = changed) } }
                if (!changed.enabled && state.value.record.session != null) notifications.stop()
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { mutableState.value = state.value.copy(error = "Réglage non enregistré. Réessayez.") }
            finally { mutableState.value = state.value.copy(saving = false) }
        }
    }

    // Stop invalidates in-flight location checks before their asynchronous writes can complete.
    fun clearSession() {
        generation++
        stoppingSession = true
        alarms.cancel(pending(EXPIRE))
        mutableState.value = state.value.copy(record = state.value.record.copy(session = null))
        scope.launch {
            try {
                writes.withLock { repository.update { it.copy(session = null) } }
                stoppingSession = false
            }
            catch (error: CancellationException) { throw error }
            catch (_: Exception) { mutableState.value = state.value.copy(error = "Arrêt effectué, mais non enregistré. Réessayez.") }
        }
    }

    fun startNow() {
        val current = state.value
        if (!current.ready || current.saving || current.starting || stoppingSession || !current.record.routine.enabled ||
            current.record.session != null || missingAccess() != null ||
            !notifications.state.value.ready || notifications.state.value.saving || notifications.state.value.enabled) return
        mutableState.value = current.copy(starting = true, error = null)
        scope.launch {
            try {
                if (checkpoint(manual = true) != null) startService(RESTORE)
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                clearSession()
                mutableState.value = state.value.copy(error = "Suivi non démarré. Réessayez.")
            } finally { mutableState.value = state.value.copy(starting = false) }
        }
    }

    fun startNow(tripId: String) {
        if (state.value.starting || state.value.record.session != null || notifications.state.value.enabled ||
            missingAccess() != null) return
        startService(CHECK, tripId = tripId)
    }

    internal suspend fun skipTripCheck(at: Instant) {
        val store = trips ?: return
        val ids = tripAlarm!!.claim(at, Instant.now()).mapTo(hashSetOf()) { it.id }
        if (ids.isNotEmpty()) saveOutcomes(store, ids, "Suivi déjà en cours.")
        reconcile()
    }

    internal suspend fun checkpointTrips(at: Instant?, tripId: String?): WorkSession? {
        val store = trips ?: return checkpoint(manual = tripId != null)
        if (at == null && tripId == null) return null
        val now = Instant.now()
        val requestGeneration = generation
        val candidates = if (at != null) tripAlarm!!.claim(at, now) else {
            listOfNotNull(store.library.first().trip(tripId)?.takeIf { it.hasDetection() })
        }
        reconcile()
        if (candidates.isEmpty()) return null
        val ids = candidates.mapTo(hashSetOf()) { it.id }
        if (notifications.state.value.enabled || state.value.record.session != null ||
            notifications.state.value.saving || missingAccess() != null) {
            if (at != null) store.edit { library ->
                library.copy(trips = library.trips.map { if (it.id in ids) it.copy(outcome = "Suivi déjà en cours.") else it })
            }
            return null
        }

        mutableState.value = state.value.copy(starting = true, error = null)
        try {
            val zones = coroutineScope { candidates.map { trip ->
                async { refreshZone(trip)?.let { trip to it } }
            }.awaitAll().filterNotNull() }
            if (zones.isEmpty()) {
                saveOutcomes(store, ids, "Zone de départ à actualiser.")
                return null
            }
            val first = locations.current(timeoutMillis = 10_000)
            val needsAccuracy = first == null || zones.any { locations.presence(first, it.second) == WorkPresence.Uncertain }
            val fix = if (needsAccuracy) locations.current(highAccuracy = true, timeoutMillis = 20_000,
                maxAccuracyMeters = zones.minOf { it.second.radiusMeters } / 2f) ?: first else first
            val winner = fix?.let { position ->
                zones.filter { locations.presence(position, it.second) == WorkPresence.Inside }
                    .minWithOrNull(compareBy({ it.first.routine.checkTime }, { locations.distance(position, it.second) }))
            }
            var accepted: WorkSession? = null
            writes.withLock {
                if (generation != requestGeneration || stoppingSession || notifications.state.value.enabled ||
                    notifications.state.value.saving || missingAccess() != null) return@withLock
                store.startAutomatic(bootCount) { library ->
                    val chosen = winner?.let { (candidate, location) ->
                        library.trip(candidate.id)?.takeIf { current ->
                            current.hasDetection() &&
                                current.routine.copy(location = candidate.routine.location) == candidate.routine &&
                                current.routine.location == location
                        }
                    }
                    accepted = chosen?.let { WorkSession(requireNotNull(winner).second, it.routine.travelMinutes, WorkPhase.AtWork,
                        bootCount = bootCount, tripId = it.id) }
                    library.copy(session = accepted, trips = library.trips.map { trip ->
                        if (trip.id !in ids) trip else trip.copy(
                            handledDate = now.atZone(WorkZone).toLocalDate(),
                            outcome = when {
                                trip.id == chosen?.id -> "Présence confirmée dans la zone de départ."
                                fix == null -> "Position non confirmée."
                                else -> "Absent de la zone de départ."
                            })
                    })
                }
            }
            return accepted?.takeIf { generation == requestGeneration }
        } finally {
            mutableState.value = state.value.copy(starting = false)
        }
    }

    private suspend fun saveOutcomes(store: TripsStore, ids: Set<String>, message: String) {
        store.edit { library ->
            library.copy(trips = library.trips.map { if (it.id in ids) it.copy(outcome = message) else it })
        }
    }

    internal suspend fun refreshZone(trip: SavedTrip): WorkLocation? {
        val routine = trip.routine
        val now = Instant.now()
        val previous = routine.location
        val place = routine.placeId
        if (place == null || previous?.needsRefresh(now) == false) return previous
        val refreshed = try { withTimeoutOrNull(10_000) { places.location(place, routine.radiusMeters) } }
        catch (error: CancellationException) { throw error }
        catch (_: Exception) { null }
        val valid = refreshed ?: previous?.takeUnless { it.expired(Instant.now()) }
        if (valid != previous) trips?.edit { library ->
            library.updateTrip(trip.id) { saved ->
                if (saved.routine == routine) saved.copy(routine = routine.copy(location = valid)) else saved
            }
        }
        return valid
    }

    internal suspend fun checkpoint(now: Instant = Instant.now(), manual: Boolean = false): WorkSession? {
        state.first { it.ready || it.error != null }
        if (!state.value.ready || missingAccess() != null) return null
        val today = now.atZone(WorkZone).toLocalDate()
        if (!manual && today.dayOfWeek.value > 5) return null
        val startedGeneration = generation
        var claimed: RoutineRecord? = null
        writes.withLock { repository.update { saved ->
            if (!saved.routine.enabled || saved.session != null || (!manual && (saved.handledDate == today ||
                now.atZone(WorkZone).toLocalTime().isBefore(saved.routine.checkTime)))) saved
            else saved.copy(handledDate = today, outcome = null).also { claimed = it }
        } }
        val record = claimed ?: return null
        notifications.state.first { it.ready || it.error != null }
        if (notifications.state.value.enabled || generation != startedGeneration) return null
        var work = record.routine.location
        if (work == null || work.needsRefresh(now)) {
            val placeId = record.routine.placeId
            try {
                if (placeId != null) work = kotlinx.coroutines.withTimeout(10_000) { places.location(placeId, record.routine.radiusMeters) }
                val refreshed = work
                writes.withLock { repository.update { saved ->
                    if (saved.routine.location == record.routine.location && saved.routine.placeId == record.routine.placeId)
                        saved.copy(routine = saved.routine.copy(location = refreshed)) else saved
                } }
            } catch (error: CancellationException) {
                if (error !is kotlinx.coroutines.TimeoutCancellationException) throw error
            } catch (_: Exception) { /* A still-valid cached fix can be used until expiry. */ }
        }
        if (work == null || work.expired(Instant.now())) { outcome("Lieu à actualiser : ouvrez la carte avec une connexion."); return null }
        val session = WorkSession(work, record.routine.travelMinutes, bootCount = bootCount)
        return writes.withLock {
            if (generation != startedGeneration || !state.value.record.routine.enabled || notifications.state.value.enabled) null
            else {
                var accepted = false
                repository.update {
                    if (!it.routine.enabled || it.session != null || generation != startedGeneration) it
                    else it.copy(session = session).also { accepted = true }
                }
                if (!accepted || generation != startedGeneration) null else {
                    mutableState.value = state.value.copy(record = state.value.record.copy(session = session))
                    session
                }
            }
        }
    }

    suspend fun changeSession(session: WorkSession): Boolean = writes.withLock {
        val startedGeneration = generation
        var changed = false
        repository.update { record ->
            if (stoppingSession || state.value.record.session?.id != session.id || record.session?.id != session.id ||
                !record.routine.enabled || missingAccess() != null) record
            else { changed = true; record.copy(session = session) }
        }
        if (changed && generation == startedGeneration && !stoppingSession) {
            mutableState.value = state.value.copy(record = state.value.record.copy(session = session))
            scheduleExpiry(session)
            true
        } else false
    }

    suspend fun outcome(message: String) {
        writes.withLock { repository.update { it.copy(outcome = message) } }
    }

    fun scheduleExpiry(session: WorkSession) {
        alarms.cancel(pending(EXPIRE))
        val remaining = session.remainingMillis(Instant.now(), SystemClock.elapsedRealtime(), bootCount) ?: return
        if (remaining <= 0) { notifications.stop(); return }
        if (alarms.canScheduleExactAlarms()) {
            try { alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + remaining, pending(EXPIRE)) }
            catch (_: SecurityException) { notifications.stop() }
        }
    }

    fun startService(action: String, at: Instant? = null, tripId: String? = null) {
        try { context.startForegroundService(Intent(context, DepartureNotificationService::class.java).setAction(action)
            .putExtra("checkAt", at?.toEpochMilli() ?: 0L).putExtra("checkTrip", tripId)) }
        catch (_: RuntimeException) {
            clearSession()
            mutableState.value = state.value.copy(error = "Suivi non démarré. Ouvrez l'application et vérifiez les autorisations.")
        }
    }

    private fun pending(action: String) = PendingIntent.getBroadcast(context, if (action == CHECK) 20 else 21,
        Intent(context, WorkRoutineReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

class WorkRoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as ToTheHomeApplication
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                app.routine.state.first { it.ready || it.error != null }
                val routine = app.routine
                when (intent.action) {
                    WorkRoutineController.CHECK -> if (routine.missingAccess() == null) {
                        val at = intent.data?.lastPathSegment?.toLongOrNull()?.let(Instant::ofEpochMilli)
                        if (at != null) routine.startService(WorkRoutineController.CHECK, at)
                        else routine.reconcile()
                    }
                    WorkRoutineController.EXPIRE -> {
                        val session = routine.state.value.record.session
                        if (session?.remainingMillis(Instant.now(), SystemClock.elapsedRealtime(), routine.bootCount)?.let { it <= 0 } == true)
                            app.notifications.stop()
                    }
                    else -> {
                        routine.reconcile(resetAlarm = true)
                        if (routine.state.value.record.session != null && routine.missingAccess() == null)
                            routine.startService(WorkRoutineController.RESTORE)
                    }
                }
            } finally { pending.finish() }
        }
    }
}
