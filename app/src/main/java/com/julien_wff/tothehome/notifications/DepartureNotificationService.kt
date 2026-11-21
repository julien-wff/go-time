package com.julien_wff.tothehome.notifications

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import com.julien_wff.tothehome.ToTheHomeApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import java.time.Instant

class DepartureNotificationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as ToTheHomeApplication
    private val renderer by lazy { DepartureNotifications(this) }
    private var monitoring: Job? = null
    private var lastContent: Pair<DepartureNotificationContent, com.julien_wff.tothehome.domain.NotificationStyle>? = null
    private val clockChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { lastContent = null }
    }

    override fun onCreate() {
        super.onCreate()
        renderer.createChannel()
        registerReceiver(clockChanges, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }, RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == DepartureNotifications.ACTION_STOP) {
            app.notifications.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        if (monitoring != null) return START_STICKY
        startForeground(DepartureNotifications.NOTIFICATION_ID,
            renderer.build(DepartureNotificationContent.from(app.departures.state.value, Instant.now()),
                app.notifications.state.value.style), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        monitoring = scope.launch {
            val controller = app.notifications
            controller.state.first { it.ready && !it.saving || it.error != null }
            val ticks = flow {
                while (true) { emit(Instant.now()); delay(1_000) }
            }
            combine(app.departures.state, controller.state, ticks) { board, settings, now ->
                Triple(board, settings, now)
            }.collect { (board, settings, now) ->
                if (!settings.ready || !settings.enabled || !controller.canNotify()) {
                    controller.stop()
                    stopSelf()
                    monitoring?.cancel()
                    return@collect
                }
                app.departures.refresh()
                val presentation = DepartureNotificationContent.from(board, now) to settings.style
                if (presentation != lastContent) {
                    try {
                        getSystemService(android.app.NotificationManager::class.java).notify(
                            DepartureNotifications.NOTIFICATION_ID, renderer.build(presentation.first, presentation.second))
                        lastContent = presentation
                    } catch (_: SecurityException) {
                        controller.stop()
                        stopSelf()
                        monitoring?.cancel()
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        unregisterReceiver(clockChanges)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
