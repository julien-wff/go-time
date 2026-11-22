package com.julien_wff.tothehome

import android.os.Bundle
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.julien_wff.tothehome.data.PrimCatalogueRepository
import com.julien_wff.tothehome.ui.AppRoute
import com.julien_wff.tothehome.ui.DeparturesViewModel
import com.julien_wff.tothehome.ui.SettingsViewModel
import com.julien_wff.tothehome.ui.theme.ToTheHomeTheme
import com.julien_wff.tothehome.notifications.DepartureNotifications

class MainActivity : ComponentActivity() {
    private var openBoardRequest by mutableIntStateOf(0)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as ToTheHomeApplication
        val journeys = app.journeys
        if (savedInstanceState == null && intent.getBooleanExtra(DepartureNotifications.OPEN_BOARD, false)) {
            openBoardRequest++
            intent.removeExtra(DepartureNotifications.OPEN_BOARD)
        }
        val models = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
                DeparturesViewModel::class.java -> DeparturesViewModel(shared = app.departures)
                SettingsViewModel::class.java -> SettingsViewModel(PrimCatalogueRepository(BuildConfig.PRIM_API_KEY), journeys)
                else -> error("Unknown ViewModel: ${modelClass.name}")
            } as T
        })
        val departures = models[DeparturesViewModel::class.java]
        val settings = models[SettingsViewModel::class.java]
        setContent { ToTheHomeTheme { AppRoute(departures, settings, app.notifications, openBoardRequest, app.routine) } }
    }

    override fun onResume() {
        super.onResume()
        (application as ToTheHomeApplication).notifications.reconcile()
        (application as ToTheHomeApplication).routine.reconcile()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(DepartureNotifications.OPEN_BOARD, false)) {
            openBoardRequest++
            intent.removeExtra(DepartureNotifications.OPEN_BOARD)
        }
    }
}
