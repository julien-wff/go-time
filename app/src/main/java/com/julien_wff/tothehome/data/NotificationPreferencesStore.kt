package com.julien_wff.tothehome.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.julien_wff.tothehome.domain.NotificationPreferences
import com.julien_wff.tothehome.domain.NotificationPreferencesRepository
import com.julien_wff.tothehome.domain.NotificationStyle
import kotlinx.coroutines.flow.map

class NotificationPreferencesStore(private val store: DataStore<Preferences>) : NotificationPreferencesRepository {
    private val styleKey = stringPreferencesKey("notification_style")
    private val bootKey = intPreferencesKey("notification_enabled_boot")

    override val preferences = store.data.map { values ->
        NotificationPreferences(
            NotificationStyle.entries.firstOrNull { it.name == values[styleKey] } ?: NotificationStyle.LiveUpdate,
            values[bootKey],
        )
    }

    override suspend fun setStyle(style: NotificationStyle) {
        store.edit { it[styleKey] = style.name }
    }

    override suspend fun setEnabledBootCount(bootCount: Int?) {
        store.edit { values ->
            if (bootCount == null) values.remove(bootKey) else values[bootKey] = bootCount
        }
    }
}
