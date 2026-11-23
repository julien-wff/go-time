package com.julien_wff.tothehome

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.notifications.awaitNotificationChange
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationUpdateTest {
    @Test fun ambientUpdateWakesTheCpuAndCancelsWhenPresentationChanges() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        fun pendingWakeup(): Boolean = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand("dumpsys alarm")
        ).bufferedReader().use { reader ->
            reader.readText().substringBefore("App Alarm history:")
                .contains("*walarm*:departure-notification-update")
        }

        val ambient = launch(Dispatchers.Main.immediate) {
            context.awaitNotificationChange(60_000, ambient = true)
        }
        try {
            withContext(Dispatchers.Main) { /* Wait for the update to be scheduled. */ }
            assertTrue("Screen-off countdown needs a wake-up alarm, not a coroutine delay", pendingWakeup())
        } finally {
            ambient.cancelAndJoin()
        }
        assertFalse("Changing content or stopping must cancel the previous alarm", pendingWakeup())

        val awake = launch(Dispatchers.Main.immediate) {
            context.awaitNotificationChange(60_000, ambient = false)
        }
        try {
            withContext(Dispatchers.Main) { }
            assertFalse("Awake updates do not need wake-up alarms", pendingWakeup())
        } finally {
            awake.cancelAndJoin()
        }
        withTimeout(15_000) { context.awaitNotificationChange(100, ambient = true) }
        assertFalse("Delivered alarms must not remain scheduled", pendingWakeup())
    }
}
