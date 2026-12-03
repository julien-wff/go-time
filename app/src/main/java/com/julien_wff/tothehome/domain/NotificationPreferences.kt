package com.julien_wff.tothehome.domain

import kotlinx.coroutines.flow.Flow

data class NotificationPreferences(
    val enabledBootCount: Int? = null,
    val leaveByCountdownEnabled: Boolean = false,
    val tripId: String? = null,
) {
    fun isEnabled(bootCount: Int): Boolean = enabledBootCount != null && enabledBootCount == bootCount
}

interface NotificationPreferencesRepository {
    val preferences: Flow<NotificationPreferences>
    suspend fun setEnabledBootCount(bootCount: Int?)
    suspend fun setTrackedTrip(bootCount: Int, tripId: String) = setEnabledBootCount(bootCount)
    suspend fun setLeaveByCountdownEnabled(enabled: Boolean)
}
