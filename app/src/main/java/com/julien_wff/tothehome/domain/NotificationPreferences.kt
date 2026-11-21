package com.julien_wff.tothehome.domain

import kotlinx.coroutines.flow.Flow

enum class NotificationStyle { LiveUpdate, Custom }

data class NotificationPreferences(
    val style: NotificationStyle = NotificationStyle.LiveUpdate,
    val enabledBootCount: Int? = null,
) {
    fun isEnabled(bootCount: Int): Boolean = enabledBootCount != null && enabledBootCount == bootCount
}

interface NotificationPreferencesRepository {
    val preferences: Flow<NotificationPreferences>
    suspend fun setStyle(style: NotificationStyle)
    suspend fun setEnabledBootCount(bootCount: Int?)
}
