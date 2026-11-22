package com.julien_wff.tothehome.data

import android.content.Context
import android.location.Address
import android.location.Geocoder
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

class WorkAddressGeocoder(context: Context) {
    private val geocoder = Geocoder(context.applicationContext, Locale.FRANCE)
    private var cached: Pair<Pair<Double, Double>, String>? = null

    suspend fun address(latitude: Double, longitude: Double): String? {
        val point = latitude to longitude
        cached?.takeIf { it.first == point }?.let { return it.second }
        if (!Geocoder.isPresent()) return null
        val result = withTimeoutOrNull(10_000) {
            suspendCancellableCoroutine { continuation ->
                try {
                    geocoder.getFromLocation(latitude, longitude, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (continuation.isActive) continuation.resume(addresses.firstOrNull()?.workAddress())
                        }
                        override fun onError(errorMessage: String?) {
                            if (continuation.isActive) continuation.resume(null)
                        }
                    })
                } catch (_: RuntimeException) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
        if (result != null) cached = point to result
        return result
    }
}

internal fun Address.workAddress(): String? {
    val street = listOfNotNull(subThoroughfare?.takeIf { it.isNotBlank() }, thoroughfare?.takeIf { it.isNotBlank() })
        .joinToString(" ")
    val city = (locality ?: subAdminArea)?.takeIf { it.isNotBlank() }
    return listOfNotNull(street.takeIf { it.isNotBlank() }, city).distinct().joinToString(", ").takeIf { it.isNotBlank() }
        ?: getAddressLine(0)?.takeIf { it.isNotBlank() }
}
