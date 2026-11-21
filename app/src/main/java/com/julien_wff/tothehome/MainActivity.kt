package com.julien_wff.tothehome

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.julien_wff.tothehome.data.PrimDeparturesRepository
import com.julien_wff.tothehome.data.PrimCatalogueRepository
import com.julien_wff.tothehome.data.JourneyPreferences
import com.julien_wff.tothehome.data.journeyDataStore
import com.julien_wff.tothehome.ui.AppRoute
import com.julien_wff.tothehome.ui.DeparturesViewModel
import com.julien_wff.tothehome.ui.SettingsViewModel
import com.julien_wff.tothehome.ui.theme.ToTheHomeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val journeys = JourneyPreferences(applicationContext.journeyDataStore)
        val models = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
                DeparturesViewModel::class.java -> DeparturesViewModel(PrimDeparturesRepository(BuildConfig.PRIM_API_KEY), journeys)
                SettingsViewModel::class.java -> SettingsViewModel(PrimCatalogueRepository(BuildConfig.PRIM_API_KEY), journeys)
                else -> error("Unknown ViewModel: ${modelClass.name}")
            } as T
        })
        val departures = models[DeparturesViewModel::class.java]
        val settings = models[SettingsViewModel::class.java]
        setContent { ToTheHomeTheme { AppRoute(departures, settings) } }
    }
}
