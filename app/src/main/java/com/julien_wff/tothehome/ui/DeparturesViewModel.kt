package com.julien_wff.tothehome.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.julien_wff.tothehome.domain.Departure
import com.julien_wff.tothehome.domain.DeparturesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant

data class DeparturesState(
    val departures: List<Departure> = emptyList(),
    val refreshing: Boolean = false,
    val updatedAt: Instant? = null,
    val error: String? = null,
    val nextRefreshAt: Instant? = null,
)

class DeparturesViewModel(private val repository: DeparturesRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(DeparturesState())
    val state = mutableState.asStateFlow()
    private var lastAttempt: Instant? = null

    fun refresh() {
        if (mutableState.value.refreshing) return
        // Manual and automatic requests share one foreground quota budget.
        if (lastAttempt?.plusSeconds(90)?.isAfter(Instant.now()) == true) return
        lastAttempt = Instant.now()
        mutableState.value = mutableState.value.copy(refreshing = true, nextRefreshAt = lastAttempt?.plusSeconds(90))
        viewModelScope.launch {
            try {
                mutableState.value = DeparturesState(repository.fetch(), updatedAt = Instant.now(), nextRefreshAt = lastAttempt?.plusSeconds(90))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(refreshing = false,
                    error = if (error is IOException && error.message?.startsWith("Accès") == true ||
                        error is IOException && error.message?.startsWith("Limite") == true)
                        error.message else "Impossible d’actualiser les horaires. Vérifiez votre connexion ou réessayez plus tard.")
            }
        }
    }
}
