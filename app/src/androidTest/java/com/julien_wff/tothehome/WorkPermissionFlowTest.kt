package com.julien_wff.tothehome

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.data.WorkRoutinePreferences
import com.julien_wff.tothehome.data.journeyDataStore
import com.julien_wff.tothehome.domain.*
import com.julien_wff.tothehome.ui.SettingsHome
import com.julien_wff.tothehome.ui.theme.ToTheHomeTheme
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opt in after revoking only background location on the emulator before starting instrumentation. */
@RunWith(AndroidJUnit4::class)
class WorkPermissionFlowTest {
    @get:Rule val compose = createComposeRule()

    private fun find(node: AccessibilityNodeInfo?, text: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString()?.equals(text, ignoreCase = true) == true) return node
        for (index in 0 until node.childCount) find(node.getChild(index), text)?.let { return it }
        return null
    }

    @Test fun backgroundRequestOpensTheLocationPermissionPage(): Unit = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("permissionFlow") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val app = context.applicationContext as FixtureApplication
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
        for (permission in listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION)) instrumentation.uiAutomation.grantRuntimePermission(context.packageName, permission)
        val preferences = WorkRoutinePreferences(context.journeyDataStore)
        val original = preferences.records.first()
        try {
            preferences.update { RoutineRecord(WorkRoutine(true, WorkLocation(48.9, 2.3))) }
            compose.setContent { ToTheHomeTheme { SettingsHome(Journey.Default, {}, {}, app.routine, app.notifications, {}) } }
            compose.waitUntil(5000) { app.routine.state.value.issue == "Autoriser la position en permanence" }
            repeat(2) { attempt ->
                compose.onNodeWithText("Autoriser en permanence").performScrollTo().performClick()
                compose.onNodeWithText("Continuer").performClick()
                withTimeout(15_000) {
                    while (true) {
                        compose.waitForIdle()
                        val option = find(instrumentation.uiAutomation.rootInActiveWindow, "Allow all the time")
                        if (option != null && option.packageName?.toString() != context.packageName) break
                        delay(100)
                    }
                }
                assertNull(find(instrumentation.uiAutomation.rootInActiveWindow, "App info"))
                if (attempt == 0) {
                    instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    compose.waitForIdle()
                }
            }
            val directory = File(context.getExternalFilesDir(null), "routine-captures").apply { mkdirs() }
            instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
                File(directory, "background-location-permission.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        } finally {
            instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            preferences.update { original }
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }
}
