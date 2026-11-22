package com.julien_wff.tothehome.data

import android.content.Context
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.julien_wff.tothehome.BuildConfig
import com.julien_wff.tothehome.domain.WorkLocation
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout

class WorkPlaces(private val context: Context) {
    fun initialize(): Boolean {
        if (BuildConfig.GOOGLE_MAPS_API_KEY.isBlank()) return false
        if (!Places.isInitialized()) Places.initializeWithNewPlacesApiEnabled(context, BuildConfig.GOOGLE_MAPS_API_KEY)
        return true
    }

    suspend fun location(id: String, radius: Int, token: AutocompleteSessionToken? = null): WorkLocation = withTimeout(20_000) {
        check(initialize()) { "La recherche de lieux est indisponible dans cette version." }
        val request = FetchPlaceRequest.builder(id, listOf(Place.Field.ID, Place.Field.LOCATION))
            .apply { if (token != null) setSessionToken(token) }.build()
        suspendCancellableCoroutine { continuation ->
            Places.createClient(context).fetchPlace(request)
                .addOnSuccessListener { result ->
                    if (continuation.isActive) {
                        val point = result.place.location
                        if (point == null) continuation.resumeWithException(IllegalStateException("Ce lieu n'a pas de position."))
                        else continuation.resume(WorkLocation(point.latitude, point.longitude, radius, id, Instant.now()))
                    }
                }.addOnFailureListener {
                    android.util.Log.w("WorkPlaces", "Place lookup failed (${(it as? com.google.android.gms.common.api.ApiException)?.statusCode})")
                    if (continuation.isActive) continuation.resumeWithException(it)
                }
        }
    }
}
