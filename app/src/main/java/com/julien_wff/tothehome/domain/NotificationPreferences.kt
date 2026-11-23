package com.julien_wff.tothehome.domain

import kotlinx.coroutines.flow.Flow

data class NotificationPreferences(
    val enabledBootCount: Int? = null,
    val leaveByCountdownEnabled: Boolean = false,
) {
    fun isEnabled(bootCount: Int): Boolean = enabledBootCount != null && enabledBootCount == bootCount
}

interface NotificationPreferencesRepository {
    val preferences: Flow<NotificationPreferences>
    suspend fun setEnabledBootCount(bootCount: Int?)
    suspend fun setLeaveByCountdownEnabled(enabled: Boolean)
}
