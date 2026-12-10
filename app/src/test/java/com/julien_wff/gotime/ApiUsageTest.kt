package com.julien_wff.gotime

import com.julien_wff.gotime.data.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ApiUsageTest {
    private val observed = Instant.parse("2026-12-10T18:54:41Z")
    private val reset = Instant.parse("2026-12-11T00:00:00Z")
    private val primHeaders = mapOf(
        "Date" to "Thu, 10 Dec 2026 18:54:41 GMT",
        "X-RateLimit-Limit-day" to "1000",
        "X-RateLimit-Remaining-day" to "876",
        "RateLimit-Limit" to "1000",
        "RateLimit-Remaining" to "876",
        "RateLimit-Reset" to "18319",
    )

    @Test fun readsPrimsDailyWindowAndUsesServerNumbers() {
        for (api in listOf(QuotaApi.Departures, QuotaApi.Navitia)) {
            val reading = quotaReading(api, 200, primHeaders::get)
            assertEquals(QuotaReading(1000, 876, observed, reset), reading)
            assertEquals(124L, reading!!.used)
        }
        val exhausted = primHeaders + mapOf("RateLimit-Remaining" to "0", "X-RateLimit-Remaining-day" to "0")
        assertEquals(1000L, quotaReading(QuotaApi.Departures, 429, exhausted::get)!!.used)
    }

    @Test fun readsRelationsAbsoluteResetAndRejectsUnusableHeaders() {
        val relations = mapOf(
            "Date" to primHeaders.getValue("Date"),
            "X-RateLimit-Limit" to "1000000",
            "X-RateLimit-Remaining" to "999999",
            "X-RateLimit-Reset" to "2026-12-11 00:00:00+00:00",
        )
        assertEquals(QuotaReading(1000000, 999999, observed, reset),
            quotaReading(QuotaApi.Relations, 200, relations::get))
        assertNull(quotaReading(QuotaApi.Relations, 200, (relations - "X-RateLimit-Reset")::get))
        assertNull(quotaReading(QuotaApi.Relations, 200, (relations + ("X-RateLimit-Remaining" to "-1"))::get))
        assertNull(quotaReading(QuotaApi.Relations, 200, (relations + ("Date" to "bad date"))::get))
        assertNull(quotaReading(QuotaApi.Navitia, 200, (primHeaders + ("RateLimit-Limit" to "5"))::get))
        assertNull(quotaReading(QuotaApi.Navitia, 403, primHeaders::get))
    }

    @Test fun refreshCoalescesTapsAndKeepsCurrentReadingsAfterPartialFailure() = runTest {
        var now = observed
        var navitiaFails = false
        val requested = mutableListOf<QuotaApi>()
        val usage = ApiUsage("test", this, { now }) { api, _, _ ->
            requested += api
            if (api == QuotaApi.Navitia && navitiaFails) throw IOException("offline")
            QuotaReading(1000, 876, now, reset)
        }
        assertTrue(requested.isEmpty())
        usage.refresh(null)
        usage.refresh(null)
        advanceUntilIdle()
        assertEquals(QuotaApi.entries, requested)
        assertFalse(usage.state.value.incomplete)
        now = now.plusSeconds(1)
        navitiaFails = true
        usage.refresh(null)
        advanceUntilIdle()
        assertEquals(6, requested.size)
        assertTrue(usage.state.value.incomplete)
        assertFalse(usage.state.value.refreshing)
        assertEquals(observed, usage.state.value.readings.getValue(QuotaApi.Navitia).observedAt)
        assertEquals(now, usage.state.value.readings.getValue(QuotaApi.Departures).observedAt)
    }

    @Test fun blankKeyOnlyRequestsPublicRelationsAndExpiredReadingIsRejected() = runTest {
        val requested = mutableListOf<QuotaApi>()
        val usage = ApiUsage("", this, { reset }) { api, _, key ->
            requested += api
            assertNull(key)
            QuotaReading(1000, 876, observed, reset)
        }
        usage.refresh(null)
        advanceUntilIdle()
        assertEquals(listOf(QuotaApi.Relations), requested)
        assertTrue(usage.state.value.readings.isEmpty())
    }
}
