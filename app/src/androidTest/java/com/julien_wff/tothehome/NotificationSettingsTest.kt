package com.julien_wff.tothehome

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.domain.*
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
                        { state.value = state.value.copy(enabled = it) }, {}, {})
                }
            }
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Suivre les prochains départs"))
        compose.onNodeWithText("Suivre les prochains départs").performClick()
        compose.onNodeWithText("Personnalisée").assertDoesNotExist()
        compose.onNodeWithText("Native · Now Bar").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(state.value.enabled)
            assertEquals(0, journeySaves)
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Notifications en direct"))
        compose.waitForIdle()
        val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "notification-captures").apply { mkdirs() }
        File(directory, "notification-settings.png").outputStream().use {
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        screenshot.recycle()
    }

    @Test fun leaveBySettingIsEditableWithoutTrackingAndDuringAutomaticSessions() {
        val state = mutableStateOf(NotificationSettingsState(ready = true))
        val session = mutableStateOf<WorkSession?>(null)
        var starts = 0
        compose.setContent {
            ToTheHomeTheme { Surface {
                Column { NotificationSettingsContent(state.value, { starts++ }, {}, {},
                    activeSession = session.value,
                    onLeaveByCountdown = { state.value = state.value.copy(leaveByCountdownEnabled = it) }) }
            } }
        }
        compose.onNodeWithText("Compte à rebours avant de partir").performClick()
        compose.runOnIdle {
            assertTrue(state.value.leaveByCountdownEnabled)
            assertFalse(state.value.enabled)
            assertEquals(0, starts)
            session.value = WorkSession(
                WorkLocation(48.9, 2.3), 10,
                WorkPhase.AtWork, bootCount = 0)
        }
        compose.onNodeWithText("Au travail").assertIsDisplayed()
        compose.onNodeWithText("Suivre les prochains départs").assertDoesNotExist()
        compose.onNodeWithText("Compte à rebours avant de partir").performClick()
        compose.runOnIdle { assertFalse(state.value.leaveByCountdownEnabled); assertEquals(0, starts) }
    }

    @Test fun promotionAndPermissionRecoveryAreVisibleOnlyWhereRelevant() {
        val state = mutableStateOf(NotificationSettingsState(ready = true, allowed = false))
        var promotionSettings: Boolean? = null
        compose.setContent {
            ToTheHomeTheme { Surface {
                Column { NotificationSettingsContent(state.value, {},
                    { promotionSettings = it }, {}) }
            } }
        }
        compose.onNodeWithText("Autoriser les notifications").performClick()
        compose.runOnIdle {
            assertEquals(false, promotionSettings)
            state.value = state.value.copy(allowed = true)
        }
        compose.onNodeWithText("Autoriser les notifications en direct").performClick()
        compose.runOnIdle {
            assertEquals(true, promotionSettings)
            state.value = state.value.copy(promotionAllowed = true)
        }
        compose.onNodeWithText("Notifications en direct").performClick()
        compose.runOnIdle {
            assertEquals(true, promotionSettings)
        }
        compose.onNodeWithText("Notifications en direct").assertExists()
    }
}
