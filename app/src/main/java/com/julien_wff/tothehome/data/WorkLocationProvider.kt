package com.julien_wff.tothehome.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.CancellationSignal
import android.os.SystemClock
import com.julien_wff.tothehome.domain.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class WorkLocationProvider(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    val precise get() = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val foreground get() = precise ||
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val background get() = context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
    val enabled get() = manager.isLocationEnabled
    private fun provider(): String? = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER,
        LocationManager.GPS_PROVIDER).firstOrNull { manager.hasProvider(it) && manager.isProviderEnabled(it) }

    @android.annotation.SuppressLint("MissingPermission")
    suspend fun current(highAccuracy: Boolean = false, timeoutMillis: Long = 20_000,
        maxAccuracyMeters: Float = Float.MAX_VALUE, allowApproximate: Boolean = false): Location? {
        if (!(if (allowApproximate) foreground else precise) || !enabled) return null
        if (highAccuracy) return withTimeoutOrNull(timeoutMillis) {
            // A one-shot retry can immediately return the same coarse fix on Samsung.
            updates(highAccuracy = true).firstOrNull { it.accuracy <= maxAccuracyMeters }
        }
        val provider = provider() ?: return null
        return withTimeoutOrNull(timeoutMillis) {
            suspendCancellableCoroutine { continuation ->
                val cancellation = CancellationSignal()
                continuation.invokeOnCancellation { cancellation.cancel() }
                try {
                    manager.getCurrentLocation(provider, LocationRequest.Builder(0)
                        .setQuality(if (highAccuracy) LocationRequest.QUALITY_HIGH_ACCURACY
                            else LocationRequest.QUALITY_BALANCED_POWER_ACCURACY)
                        .setDurationMillis(timeoutMillis).build(), cancellation, context.mainExecutor) { location ->
                        if (continuation.isActive) continuation.resume(location?.takeIf(::fresh))
                    }
                } catch (_: RuntimeException) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun updates(highAccuracy: Boolean = false) = callbackFlow {
        val providers = (if (highAccuracy) listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER) else listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER))
            .filter { manager.hasProvider(it) && manager.isProviderEnabled(it) }
            .ifEmpty { listOfNotNull(provider()) }
        if (!precise || !enabled || providers.isEmpty()) { close(); return@callbackFlow }
        val listener = LocationListener { if (fresh(it)) trySend(it) }
        val request = LocationRequest.Builder(if (highAccuracy) 5_000 else 30_000)
                .setQuality(if (highAccuracy) LocationRequest.QUALITY_HIGH_ACCURACY else LocationRequest.QUALITY_BALANCED_POWER_ACCURACY)
                .setMinUpdateIntervalMillis(if (highAccuracy) 5_000 else 15_000)
                .setMinUpdateDistanceMeters(0f)
                .apply { if (highAccuracy) setDurationMillis(30_000) }.build()
        var registered = false
        for (provider in providers) {
            try {
                manager.requestLocationUpdates(provider, request, context.mainExecutor, listener)
                registered = true
            } catch (_: RuntimeException) { /* Other available providers can still supply a fix. */ }
        }
        if (!registered) close()
        awaitClose { manager.removeUpdates(listener) }
    }

    private fun fresh(location: Location) = location.hasAccuracy() &&
        SystemClock.elapsedRealtime() - location.elapsedRealtimeNanos / 1_000_000 in 0..60_000

    fun presence(location: Location, work: WorkLocation): WorkPresence {
        if (!fresh(location)) return WorkPresence.Uncertain
        return workPresence(distance(location, work), location.accuracy, work.radiusMeters)
    }

    fun distance(location: Location, zone: WorkLocation): Float {
        val result = FloatArray(1)
        Location.distanceBetween(location.latitude, location.longitude, zone.latitude, zone.longitude, result)
        return result[0]
    }
}
