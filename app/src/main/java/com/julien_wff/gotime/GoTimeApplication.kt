package com.julien_wff.gotime

import android.app.Application
import com.julien_wff.gotime.data.DeparturesMonitor
import com.julien_wff.gotime.data.ApiUsage
import com.julien_wff.gotime.data.TripsStore
import com.julien_wff.gotime.data.WorkMotionProvider
import com.julien_wff.gotime.data.NotificationPreferencesStore
import com.julien_wff.gotime.data.PrimDeparturesRepository
import com.julien_wff.gotime.data.journeyDataStore
import com.julien_wff.gotime.notifications.NotificationController
import com.julien_wff.gotime.notifications.WorkRoutineController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

open class GoTimeApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val applicationScope get() = scope
    val trips by lazy { TripsStore(journeyDataStore) }
    val journeys by lazy { trips.journeys }
    internal val workMotion by lazy { WorkMotionProvider(this) }
    internal open val apiUsage by lazy { ApiUsage(BuildConfig.PRIM_API_KEY, scope) }
    open val departures: DeparturesMonitor by lazy {
        DeparturesMonitor(PrimDeparturesRepository(BuildConfig.PRIM_API_KEY, apiUsage::getJson), journeys, scope, routeScoped = true)
    }
    val notifications: NotificationController by lazy {
        NotificationController(this, NotificationPreferencesStore(journeyDataStore), scope) { routine.clearSession() }
    }
    val routine: WorkRoutineController by lazy { WorkRoutineController(this, trips.routines, notifications, scope, trips) }
}
