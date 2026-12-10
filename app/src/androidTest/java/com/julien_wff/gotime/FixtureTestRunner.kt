package com.julien_wff.gotime

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import com.julien_wff.gotime.data.DeparturesMonitor
import com.julien_wff.gotime.data.ApiUsage
import com.julien_wff.gotime.data.QuotaApi
import com.julien_wff.gotime.data.QuotaReading
import com.julien_wff.gotime.domain.Departure
import com.julien_wff.gotime.domain.DeparturesRepository
import com.julien_wff.gotime.domain.Journey
import com.julien_wff.gotime.domain.SavedTrip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import java.io.IOException

// Activity/service tests must never call PRIM or consume the personal API quota.
class FixtureTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(cl, FixtureApplication::class.java.name, context)
}

class FixtureApplication : GoTimeApplication() {
    override fun onCreate() {
        super.onCreate()
        runBlocking {
            trips.edit { if (it.trips.isEmpty()) it.copy(trips = listOf(SavedTrip("fixture", Journey.Default))) else it }
        }
    }
    val requests = AtomicInteger()
    val quotaRequests = AtomicInteger()
    override val apiUsage by lazy {
        ApiUsage("fixture", applicationScope) { api, _, _ ->
            quotaRequests.incrementAndGet()
            val now = Instant.now()
            when (api) {
                QuotaApi.Departures -> QuotaReading(1000, 876, now, now.plusSeconds(3600))
                QuotaApi.Navitia -> QuotaReading(1000, 0, now, now.plusSeconds(3600))
                QuotaApi.Relations -> QuotaReading(1000000, 999999, now, now.plusSeconds(3600))
            }
        }
    }
    @Volatile var predictionAgeSeconds = 0L
    @Volatile var failDepartures = false
    override val departures: DeparturesMonitor by lazy {
        DeparturesMonitor(DeparturesRepository {
            requests.incrementAndGet()
            if (failDepartures) throw IOException("Synthetic offline response")
            val now = Instant.now()
            listOf(420L, 840L, 1260L, 1800L).mapIndexed { index, seconds ->
                Departure("fixture-" + index, now.plusSeconds(seconds), now.plusSeconds(seconds),
                    now.minusSeconds(predictionAgeSeconds), now.plusSeconds(600), "", "ERMU", "5", "", true, 0, false)
            }
        }, journeys, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), routeScoped = true)
    }
}
