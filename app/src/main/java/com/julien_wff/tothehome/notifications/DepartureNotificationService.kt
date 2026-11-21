package com.julien_wff.tothehome.notifications

import android.app.Service
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import com.julien_wff.tothehome.ToTheHomeApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import java.time.Instant

class DepartureNotificationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as ToTheHomeApplication
    private val renderer by lazy { DepartureNotifications(this) }
    private var monitoring: Job? = null
    private var lastPresentation: Triple<DepartureNotificationContent, Boolean, Boolean>? = null
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val ambient = MutableStateFlow(false)
    private val presentationChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            lastPresentation = null
            ambient.value = !getSystemService(PowerManager::class.java).isInteractive
        }
    }

    override fun onCreate() {
        super.onCreate()
        renderer.createChannel()
        ambient.value = !getSystemService(PowerManager::class.java).isInteractive
        registerReceiver(presentationChanges, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }, RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == DepartureNotifications.ACTION_STOP) {
            app.notifications.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        val content = DepartureNotificationContent.from(app.departures.state.value, Instant.now())
        val locked = keyguard.isKeyguardLocked
        startForeground(DepartureNotifications.NOTIFICATION_ID,
            renderer.build(content, ambient.value, locked),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        lastPresentation = Triple(content, ambient.value, locked)
        if (monitoring?.isActive == true) return START_STICKY
        monitoring = scope.launch {
            try {
                val controller = app.notifications
                controller.state.first { it.ready && !it.saving || it.error != null }
                val ticks = flow {
                    while (true) { emit(Instant.now()); delay(1_000) }
                }
                combine(app.departures.state, controller.state, ticks, ambient) { board, settings, now, ambient ->
                    Triple(DepartureNotificationContent.from(board, now), settings, ambient)
                }.collect { (content, settings, ambient) ->
                    if (!settings.ready || !settings.enabled || !controller.canNotify()) {
                        // Disabling already persists Stop; do not race another write against re-enabling.
                        if (settings.enabled) controller.stop()
                        stopSelf()
                        throw CancellationException("Monitoring stopped")
                    }
                    app.departures.refresh()
                    val locked = keyguard.isKeyguardLocked
                    val presentation = Triple(content, ambient, locked)
                    if (presentation != lastPresentation) {
                        try {
                            getSystemService(android.app.NotificationManager::class.java).notify(
                                DepartureNotifications.NOTIFICATION_ID, renderer.build(content, ambient, locked))
                            lastPresentation = presentation
                        } catch (_: SecurityException) {
                            controller.stop()
                            stopSelf()
                            throw CancellationException("Notifications are no longer allowed")
                        }
                    }
                }
            } finally {
                monitoring = null
                lastPresentation = null
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        monitoring = null
        lastPresentation = null
        unregisterReceiver(presentationChanges)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
