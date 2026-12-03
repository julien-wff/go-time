package com.julien_wff.tothehome.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.julien_wff.tothehome.data.TripsStore
import com.julien_wff.tothehome.data.hasDetection
import com.julien_wff.tothehome.domain.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

internal class TripCheckAlarm(private val context: Context, private val trips: TripsStore) {
    private val manager = context.getSystemService(AlarmManager::class.java)
    private val writes = Mutex()

    suspend fun reconcile(allowed: Boolean, reset: Boolean = false) = writes.withLock {
        val now = Instant.now()
        var old: Instant? = null
        var next: Instant? = null
        trips.edit { library ->
            old = library.alarmAt
            next = if (!allowed) null else if (!reset && old?.let { due(library, it, now).isNotEmpty() } == true) {
                old
            } else {
                library.trips.filter { it.hasDetection() }.minOfOrNull {
                    Instant.ofEpochMilli(nextWorkCheck(it.routine.checkTime, now, it.handledDate, it.routine.days).toEpochMilli())
                }
            }
            library.copy(alarmAt = next)
        }
        if (old != next || reset) old?.let { manager.cancel(intent(it)) }
        next?.let {
            try {
                if (old != next || reset || it.isAfter(now)) {
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.toEpochMilli(), intent(it))
                }
            } catch (_: SecurityException) {
                trips.edit { library -> if (library.alarmAt == it) library.copy(alarmAt = null) else library }
            }
        }
    }

    suspend fun claim(at: Instant, now: Instant): List<SavedTrip> = writes.withLock {
        var claimed = emptyList<SavedTrip>()
        trips.edit { library ->
            if (library.alarmAt != at || at.isAfter(now)) library
            else {
                claimed = due(library, at, now)
                val ids = claimed.mapTo(hashSetOf()) { it.id }
                library.copy(alarmAt = null, trips = library.trips.map { trip ->
                    if (trip.id in ids) trip.copy(handledDate = now.atZone(WorkZone).toLocalDate(), outcome = null)
                    else trip
                })
            }
        }
        claimed
    }

    private fun intent(at: Instant) = PendingIntent.getBroadcast(context, 20,
        Intent(context, WorkRoutineReceiver::class.java).setAction(WorkRoutineController.CHECK)
            .setData("tothehome://trip-check/${at.toEpochMilli()}".toUri()),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun due(library: TripLibrary, at: Instant, now: Instant): List<SavedTrip> {
        val day = now.atZone(WorkZone).toLocalDate()
        if (at.atZone(WorkZone).toLocalDate() != day) return emptyList()
        return library.trips.filter {
            val scheduled = day.atTime(it.routine.checkTime).atZone(WorkZone).toInstant()
            it.hasDetection() && day.dayOfWeek in it.routine.days && it.handledDate != day &&
                scheduled.toEpochMilli() >= at.toEpochMilli() && !scheduled.isAfter(now)
        }
    }
}
