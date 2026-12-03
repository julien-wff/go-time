package com.julien_wff.tothehome

import android.os.Bundle
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.julien_wff.tothehome.data.PrimCatalogueRepository
import com.julien_wff.tothehome.ui.TripsRoute
import com.julien_wff.tothehome.ui.SettingsViewModel
import com.julien_wff.tothehome.ui.theme.ToTheHomeTheme
import com.julien_wff.tothehome.notifications.DepartureNotifications

class MainActivity : ComponentActivity() {
    private var openBoardRequest by mutableIntStateOf(0)
    private var openTrip by mutableStateOf<String?>(null)
    private var foreground by mutableIntStateOf(0)
    private var restoring = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as ToTheHomeApplication
        val journeys = app.journeys
        restoring = savedInstanceState != null && lastNonConfigurationInstance != null
        foreground = savedInstanceState?.getInt("foreground") ?: 0
        openBoardRequest = savedInstanceState?.getInt("openBoardRequest") ?: 0
        openTrip = savedInstanceState?.getString("openTrip")
        readNotification(intent)
        val models = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
                SettingsViewModel::class.java -> SettingsViewModel(PrimCatalogueRepository(BuildConfig.PRIM_API_KEY), journeys, app.trips)
                else -> error("Unknown ViewModel: ${modelClass.name}")
            } as T
        })
        val settings = models[SettingsViewModel::class.java]
        setContent { ToTheHomeTheme { TripsRoute(app, settings, foreground, openBoardRequest, openTrip) } }
    }

    override fun onStart() {
        super.onStart()
        if (restoring) restoring = false else foreground++
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("foreground", foreground)
        outState.putInt("openBoardRequest", openBoardRequest)
        outState.putString("openTrip", openTrip)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        (application as ToTheHomeApplication).notifications.reconcile()
        (application as ToTheHomeApplication).routine.reconcile()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readNotification(intent)
    }

    private fun readNotification(intent: Intent) {
        if (intent.getBooleanExtra(DepartureNotifications.OPEN_BOARD, false)) {
            openTrip = intent.getStringExtra(DepartureNotifications.OPEN_TRIP)
            openBoardRequest++
            intent.removeExtra(DepartureNotifications.OPEN_BOARD)
            intent.removeExtra(DepartureNotifications.OPEN_TRIP)
        }
    }
}
