package com.julien_wff.tothehome

import android.graphics.Bitmap
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.GoogleMap
import com.julien_wff.tothehome.domain.WorkLocation
import com.julien_wff.tothehome.ui.WorkLocationPicker
import com.julien_wff.tothehome.ui.theme.ToTheHomeTheme
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opt in explicitly: this makes real Google map/autocomplete/detail requests, never PRIM requests. */
@RunWith(AndroidJUnit4::class)
class GoogleWorkPickerTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun find(node: AccessibilityNodeInfo?, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (node == null) return null
        if (predicate(node)) return node
        for (i in 0 until node.childCount) find(node.getChild(i), predicate)?.let { return it }
        return null
    }

    private suspend fun node(description: String, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo = try { withTimeout(30_000) {
        var found: AccessibilityNodeInfo?
        do {
            compose.waitForIdle()
            found = find(instrumentation.uiAutomation.rootInActiveWindow, predicate)
            if (found == null) delay(250)
        } while (found == null)
        found
    } } catch (error: TimeoutCancellationException) {
        nativeCapture("google-search-timeout")
        throw AssertionError("Native Places $description did not appear", error)
    }

    @Test fun nativeMapLoadsAndPlacesSelectionReturnsCoordinatesWithoutSavingTheRoutine() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveMaps") == "true")
        assertTrue(BuildConfig.GOOGLE_MAPS_API_KEY.isNotBlank())
        val context = instrumentation.targetContext
        val app = context.applicationContext as FixtureApplication
        var saved: WorkLocation? = null
        compose.setContent { ToTheHomeTheme {
            WorkLocationPicker(app.routine, WorkLocation(48.85, 2.35), {}, { saved = it })
        } }
        val loaded = CountDownLatch(1)
        var map: GoogleMap? = null
        onView(isAssignableFrom(MapView::class.java)).check { view, _ ->
            (view as MapView).getMapAsync { google -> map = google; google.setOnMapLoadedCallback { loaded.countDown() } }
        }
        assertTrue("Google map tiles did not load", loaded.await(30, TimeUnit.SECONDS))
        capture("google-map-picker")
        compose.onNodeWithContentDescription("Rayon de la zone de travail")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(0f) }
        compose.onNodeWithText("Rechercher une adresse ou un lieu").performClick()
        val input = node("search input") { it.isEditable }
        assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Gare Saint-Lazare Paris")
        }))
        nativeCapture("google-search-query")
        var prediction = node("prediction") { !it.isEditable && it.text?.contains("Saint-Lazare", ignoreCase = true) == true &&
            it.text.toString().trim() != "Gare Saint-Lazare Paris" }
        nativeCapture("google-search-results")
        while (!prediction.isClickable && prediction.parent != null) prediction = prediction.parent
        assertTrue(prediction.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        try {
            compose.waitUntil(30_000) {
                var selected = false
                instrumentation.runOnMainSync {
                    selected = map?.cameraPosition?.target?.let { it.latitude in 48.87..48.89 && it.longitude in 2.31..2.34 } == true
                }
                selected
            }
        } catch (error: AssertionError) {
            nativeCapture("google-selection-timeout")
            var target = "unavailable"
            instrumentation.runOnMainSync { target = map?.cameraPosition?.target.toString() }
            throw AssertionError("Selected place did not reach the map; camera=$target", error)
        }
        capture("google-map-selected")
        compose.onNodeWithText("Choisir ce lieu").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertNotNull(saved?.placeId)
            assertEquals(25, saved!!.radiusMeters)
            assertTrue(saved!!.latitude in 48.87..48.89)
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val context = instrumentation.targetContext
        val directory = File(context.getExternalFilesDir(null), "routine-captures").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun nativeCapture(name: String) {
        val context = instrumentation.targetContext
        val directory = File(context.getExternalFilesDir(null), "routine-captures").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}
