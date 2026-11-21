package com.julien_wff.tothehome

import android.app.Application
import com.julien_wff.tothehome.data.DeparturesMonitor
import com.julien_wff.tothehome.data.JourneyPreferences
import com.julien_wff.tothehome.data.NotificationPreferencesStore
import com.julien_wff.tothehome.data.PrimDeparturesRepository
import com.julien_wff.tothehome.data.journeyDataStore
import com.julien_wff.tothehome.notifications.NotificationController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

open class ToTheHomeApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val journeys by lazy { JourneyPreferences(journeyDataStore) }
    open val departures: DeparturesMonitor by lazy {
        DeparturesMonitor(PrimDeparturesRepository(BuildConfig.PRIM_API_KEY), journeys, scope)
    }
    val notifications by lazy {
        NotificationController(this, NotificationPreferencesStore(journeyDataStore), scope)
    }
}
