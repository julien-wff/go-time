package com.julien_wff.tothehome.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import com.julien_wff.tothehome.domain.NotificationPreferences
import com.julien_wff.tothehome.domain.NotificationPreferencesRepository
import kotlinx.coroutines.flow.map

class NotificationPreferencesStore(private val store: DataStore<Preferences>) : NotificationPreferencesRepository {
    private val bootKey = intPreferencesKey("notification_enabled_boot")
    private val leaveByKey = booleanPreferencesKey("notification_leave_by_countdown")

    override val preferences = store.data.map { values ->
        NotificationPreferences(
            enabledBootCount = values[bootKey],
            leaveByCountdownEnabled = values[leaveByKey] ?: false,
            tripId = values[ManualTripKey],
        )
    }

    override suspend fun setEnabledBootCount(bootCount: Int?) {
        store.edit { values ->
            if (bootCount == null) {
                values.remove(bootKey)
                values.remove(ManualTripKey)
            } else values[bootKey] = bootCount
        }
    }

    override suspend fun setTrackedTrip(bootCount: Int, tripId: String) {
        TripsStore(store).startManual(bootCount, tripId)
    }

    override suspend fun setLeaveByCountdownEnabled(enabled: Boolean) {
        store.edit { it[leaveByKey] = enabled }
    }
}
