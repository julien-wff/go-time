package com.julien_wff.gotime.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.DetectedActivity
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest

internal class WorkMotionProvider(private val context: Context) {
    private val sensors by lazy { context.getSystemService(SensorManager::class.java) }
    private val significantMotion by lazy { sensors?.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION) }
    private val permission = MutableStateFlow(hasActivityPermission())
    val walkingPermission = permission.asStateFlow()
    val walkingFallbackAvailable: Boolean
        get() = significantMotion == null && GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    fun refreshPermission() {
        permission.value = hasActivityPermission()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun updates(): Flow<Long> {
        refreshPermission()
        return significantMotion?.let(::sensorUpdates) ?: walkingPermission.flatMapLatest { granted ->
            if (granted && walkingFallbackAvailable) walkingUpdates() else emptyFlow()
        }
    }

    private fun hasActivityPermission() =
        context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    private fun sensorUpdates(sensor: Sensor): Flow<Long> = callbackFlow {
        val manager = checkNotNull(sensors)
        val listener = object : TriggerEventListener() {
            override fun onTrigger(event: TriggerEvent) {
                if (!trySend(event.timestamp / 1_000_000).isClosed &&
                    !manager.requestTriggerSensor(this, sensor)) close()
            }
        }
        if (!manager.requestTriggerSensor(listener, sensor)) close()
        awaitClose { manager.cancelTriggerSensor(listener, sensor) }
    }

    @SuppressLint("MissingPermission")
    private fun walkingUpdates(): Flow<Long> = callbackFlow {
        val client = ActivityRecognition.getClient(context)
        // A unique action keeps late callbacks and cleanup tied to this registration.
        val action = "${context.packageName}.WORK_MOTION.${UUID.randomUUID()}"
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val result = ActivityRecognitionResult.extractResult(intent) ?: return
                if (maxOf(result.getActivityConfidence(DetectedActivity.WALKING),
                        result.getActivityConfidence(DetectedActivity.ON_FOOT)) >= 60) {
                    trySend(result.elapsedRealtimeMillis)
                }
            }
        }
        context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        val callback = PendingIntent.getBroadcast(context, 0, Intent(action).setPackage(context.packageName),
            PendingIntent.FLAG_MUTABLE)
        try {
            val registration = client.requestActivityUpdates(60_000, callback)
            registration.addOnFailureListener { close() }
            awaitClose {
                registration.addOnCompleteListener {
                    try {
                        if (it.isSuccessful) client.removeActivityUpdates(callback).addOnCompleteListener { callback.cancel() }
                        else callback.cancel()
                    } catch (_: SecurityException) {
                        callback.cancel()
                    }
                }
            }
        } catch (_: SecurityException) {
            callback.cancel()
        } finally {
            context.unregisterReceiver(receiver)
        }
    }
}
