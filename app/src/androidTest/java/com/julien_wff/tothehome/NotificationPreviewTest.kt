package com.julien_wff.tothehome

import android.graphics.Bitmap
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.app.Notification
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.julien_wff.tothehome.domain.*
import com.julien_wff.tothehome.notifications.*
import com.julien_wff.tothehome.ui.theme.ToTheHomeTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant

// These are real framework RemoteViews rendered on the emulator, not Samsung/SystemUI screenshots.
@RunWith(AndroidJUnit4::class)
@Suppress("DEPRECATION") // Framework templates are inflated only in the test APK for visual inspection.
class NotificationPreviewTest {
    @get:Rule val compose = createComposeRule()

    @Test fun captureNotificationTemplates() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val renderer = DepartureNotifications(context)
        renderer.createChannel()
        val now = Instant.now()
        val board = DepartureBoardState((1..4).map {
            Departure(it.toString(), now.plusSeconds(it * 420L), now.plusSeconds(it * 420L),
                now, now.plusSeconds(600), "", "", "5", "", true, 0, false)
        }, updatedAt = now)
        val fresh = DepartureNotificationContent.from(board, now)
        val long = fresh.copy(station = "Saint-Quentin-en-Yvelines – Montigny-le-Bretonneux",
            direction = "Saint-Rémy-lès-Chevreuse", following = listOf("18:12 · Supprimé", "18:24 · Voie 2", "18:36 · +4 min de retard"))
        val samsung = renderer.build(fresh).also { renderer.addSamsungNowBarView(it, fresh) }
        val samsungLong = renderer.build(long).also { renderer.addSamsungNowBarView(it, long) }
        val ambient = renderer.build(fresh, true).also { renderer.addSamsungNowBarView(it, fresh, true) }
        val stale = DepartureNotificationContent.from(board.copy(error = "offline"), now)
        val samsungStale = renderer.build(stale).also { renderer.addSamsungNowBarView(it, stale) }
        val ambientStale = renderer.build(stale, true).also { renderer.addSamsungNowBarView(it, stale, true) }
        val leaveBy = DepartureNotificationContent.from(board, now, 1)
        val samsungLeaveBy = renderer.build(leaveBy).also { renderer.addSamsungNowBarView(it, leaveBy) }
        val ambientLeaveBy = renderer.build(leaveBy, true).also { renderer.addSamsungNowBarView(it, leaveBy, true) }
        val cases = listOf(
            Triple("samsung-leave-by-template", "Partir du travail", samsungLeaveBy),
            Triple("samsung-leave-by-ambient-template", "AOD · Partir du travail", ambientLeaveBy),
            Triple("native-leave-by-template", "Notification · Partir du travail", renderer.build(leaveBy)),
            Triple("samsung-expanded-template", "Now Bar · vue développée", samsung),
            Triple("samsung-long-template", "Now Bar · trajet long", samsungLong),
            Triple("samsung-ambient-template", "AOD · tous les départs", ambient),
            Triple("samsung-stale-template", "Now Bar · actualisation impossible", samsungStale),
            Triple("samsung-ambient-stale-template", "AOD · actualisation impossible", ambientStale),
            Triple("native-template", "Notification en direct", renderer.build(fresh)),
            Triple("native-long-template", "Trajet long et suppression", renderer.build(long)),
            Triple("native-stale-template", "Derniers horaires conservés", renderer.build(
                DepartureNotificationContent.from(board.copy(error = "offline"), now))),
        )
        var selected by mutableIntStateOf(0)
        compose.setContent {
            ToTheHomeTheme { Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
                    Text(cases[selected].second, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(20.dp))
                    key(selected) {
                        val notification = cases[selected].third
                        val builder = Notification.Builder.recoverBuilder(context, notification)
                        val views: RemoteViews = notification.extras.getParcelable(
                            DepartureNotifications.SAMSUNG_EXPANDED_VIEW, RemoteViews::class.java)
                            ?: builder.createBigContentView()
                        val custom = notification.extras.containsKey(DepartureNotifications.SAMSUNG_EXPANDED_VIEW)
                        // Simulated dark host for content previews; verify Samsung's actual material on device.
                        Surface(shape = if (custom) RoundedCornerShape(28.dp) else MaterialTheme.shapes.large,
                            color = if (custom) Color(0xFF222428) else MaterialTheme.colorScheme.surfaceContainer) {
                            AndroidView(modifier = Modifier.fillMaxWidth(), factory = { viewContext ->
                                FrameLayout(viewContext).apply {
                                    addView(views.apply(viewContext, this))
                                }
                            })
                        }
                    }
                }
            } }
        }
        val directory = File(context.getExternalFilesDir(null), "notification-captures").apply { mkdirs() }
        cases.forEachIndexed { index, item ->
            compose.runOnIdle { selected = index }
            compose.waitForIdle()
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            File(directory, item.first + ".png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
    }
}
