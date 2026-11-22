package com.julien_wff.tothehome

import android.location.Address
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.data.WorkAddressGeocoder
import com.julien_wff.tothehome.data.workAddress
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkAddressTest {
    @Test fun addressIncludesTheStreetNumberStreetAndCityWithoutCountryOrPostalNoise() {
        val address = Address(Locale.FRANCE).apply {
            subThoroughfare = "12"; thoroughfare = "Rue de la Paix"; locality = "Paris"
            postalCode = "75002"; countryName = "France"
        }
        assertEquals("12 Rue de la Paix, Paris", address.workAddress())
        address.subThoroughfare = null
        assertEquals("Rue de la Paix, Paris", address.workAddress())
        address.thoroughfare = null
        assertEquals("Paris", address.workAddress())
        address.locality = null
        assertNull(address.workAddress())
    }

    @Test fun nativeGeocoderResolvesAPublicParisAddress() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveGeocoder") == "true")
        val geocoder = WorkAddressGeocoder(InstrumentationRegistry.getInstrumentation().targetContext)
        val address = geocoder.address(48.86868, 2.33199)
        assertNotNull("Native geocoder did not return an address", address)
        assertTrue(address!!.contains("Paris", ignoreCase = true))
        assertEquals(address, geocoder.address(48.86868, 2.33199))
    }
}
