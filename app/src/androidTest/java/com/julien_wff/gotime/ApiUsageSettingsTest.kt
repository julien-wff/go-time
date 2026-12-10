package com.julien_wff.gotime

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class ApiUsageSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun quotaSubpageRefreshesOnOpenAndOnPull() {
        val app = compose.activity.application as FixtureApplication
        val back = compose.onNodeWithContentDescription("Retour")
        val settings = compose.onNodeWithContentDescription("Paramètres")
        val list = compose.onNode(hasScrollAction())

        settings.performClick()
        list.performScrollToNode(hasText("Consommation des API"))
        compose.onNodeWithText("PRIM · Navitia").assertDoesNotExist()
        assertEquals(0, app.quotaRequests.get())
        compose.onNodeWithText("Consommation des API").performClick()
        compose.waitUntil(5_000) { app.quotaRequests.get() == 3 && !app.apiUsage.state.value.refreshing }

        compose.onNodeWithText("Consommation des API").assertIsDisplayed()
        compose.onNodeWithText("PRIM · Prochains passages").assertExists()
        compose.onNodeWithText("PRIM · Navitia").assertExists()
        compose.onNodeWithText("Quota atteint").assertExists()
        compose.onNodeWithText("Accès public").assertDoesNotExist()
        compose.onNodeWithText("Relevé le", substring = true).assertDoesNotExist()
        compose.onNodeWithText("124 / ", substring = true).assertExists()

        val capture = compose.onRoot().captureToImage().asAndroidBitmap()
        File(app.getExternalFilesDir(null), "api-usage-settings.png").outputStream().use {
            capture.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        capture.recycle()
        list.performTouchInput { swipeDown() }
        compose.waitUntil(5_000) { app.quotaRequests.get() == 6 && !app.apiUsage.state.value.refreshing }

        back.performClick()
        compose.onNodeWithText("Paramètres").assertIsDisplayed()
        compose.onNodeWithText("PRIM · Navitia").assertDoesNotExist()
        list.performScrollToNode(hasText("Consommation des API"))
        compose.onNodeWithText("Consommation des API").performClick()
        compose.waitUntil(5_000) { app.quotaRequests.get() == 9 && !app.apiUsage.state.value.refreshing }
    }
}
