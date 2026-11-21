package com.julien_wff.tothehome

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.domain.Journey
import com.julien_wff.tothehome.domain.NotificationStyle
import com.julien_wff.tothehome.notifications.NotificationSettingsState
import com.julien_wff.tothehome.ui.*
import com.julien_wff.tothehome.ui.theme.ToTheHomeTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NotificationSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun notificationChangesApplyWithoutSavingJourneyAndCaptureSettings() {
        val state = mutableStateOf(NotificationSettingsState(ready = true, allowed = true, promotionAllowed = true))
        val journey = Journey.Default
        var journeySaves = 0
        compose.setContent {
            ToTheHomeTheme {
                SettingsScreen(SettingsState(original = journey, line = journey.line, stop = journey.stop, direction = journey.direction),
                    {}, {}, {}, {}, { journeySaves++ }) {
                    NotificationSettingsContent(state.value,
                        { state.value = state.value.copy(enabled = it) },
                        { state.value = state.value.copy(style = it) }, {}, {})
                }
            }
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Personnalisée"))
        compose.onNodeWithText("Personnalisée").performClick()
        compose.onNode(isToggleable()).performClick()
        compose.runOnIdle {
            assertEquals(NotificationStyle.Custom, state.value.style)
            assertTrue(state.value.enabled)
            assertEquals(0, journeySaves)
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Ces réglages s'appliquent immédiatement au trajet enregistré."))
        compose.waitForIdle()
        val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "notification-captures").apply { mkdirs() }
        File(directory, "notification-settings.png").outputStream().use {
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        screenshot.recycle()
    }

    @Test fun promotionAndPermissionRecoveryAreVisibleOnlyWhereRelevant() {
        val state = mutableStateOf(NotificationSettingsState(ready = true, allowed = false))
        var promotionSettings: Boolean? = null
        compose.setContent {
            ToTheHomeTheme { Surface {
                Column { NotificationSettingsContent(state.value, {}, {},
                    { promotionSettings = it }, {}) }
            } }
        }
        compose.onNodeWithText("Autorisations de notification").performClick()
        compose.runOnIdle {
            assertEquals(false, promotionSettings)
            state.value = state.value.copy(allowed = true)
        }
        compose.onNodeWithText("Autoriser les notifications en direct").performClick()
        compose.runOnIdle {
            assertEquals(true, promotionSettings)
            state.value = state.value.copy(promotionAllowed = true)
        }
        compose.onNodeWithText("Réglages des notifications en direct").performClick()
        compose.runOnIdle {
            assertEquals(true, promotionSettings)
            state.value = state.value.copy(style = NotificationStyle.Custom)
        }
        compose.onNodeWithText("Autoriser les notifications en direct").assertDoesNotExist()
    }
}
