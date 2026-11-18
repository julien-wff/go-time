package com.julien_wff.tothehome

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.julien_wff.tothehome.data.PrimDeparturesRepository
import com.julien_wff.tothehome.ui.DeparturesRoute
import com.julien_wff.tothehome.ui.DeparturesViewModel
import com.julien_wff.tothehome.ui.theme.ToTheHomeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                DeparturesViewModel(PrimDeparturesRepository(BuildConfig.PRIM_API_KEY)) as T
        })[DeparturesViewModel::class.java]
        setContent { ToTheHomeTheme { DeparturesRoute(model) } }
    }
}
