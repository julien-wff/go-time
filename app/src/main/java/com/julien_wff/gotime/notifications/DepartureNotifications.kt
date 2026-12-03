package com.julien_wff.gotime.notifications

import android.app.Notification
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.ForegroundColorSpan
import android.graphics.Typeface
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.toColorInt
import androidx.core.graphics.ColorUtils
import com.julien_wff.gotime.MainActivity
import com.julien_wff.gotime.R

class DepartureNotifications(private val context: Context) {
    companion object {
        const val CHANNEL_ID = "departure_monitoring"
        const val NOTIFICATION_ID = 1001
        internal const val SAMSUNG_EXPANDED_VIEW = "android.ongoingActivityNoti.nowbarExpandRemoteView"
        const val OPEN_BOARD = "open_departure_board"
        const val OPEN_TRIP = "open_trip_id"
        const val ACTION_STOP = "com.julien_wff.gotime.STOP_MONITORING"
    }

    fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.departure_monitoring_name),
            NotificationManager.IMPORTANCE_LOW).apply {
            description = context.getString(R.string.departure_monitoring_description)
            setSound(null, null)
            enableVibration(false)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun checking(automatic: Boolean = true): Notification {
        val stop = PendingIntent.getService(context, 1,
            Intent(context, DepartureNotificationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_departure_notification)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentTitle(if (automatic) "Vérification de la zone de départ"
                else context.getString(R.string.departure_monitoring_name))
            .setContentText(if (automatic) "Recherche de votre position…" else "Chargement des horaires…")
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED)
            .addAction(Notification.Action.Builder(null, context.getString(R.string.notification_stop), stop).build())
            .setDeleteIntent(stop).build()
    }

    fun build(content: DepartureNotificationContent, ambient: Boolean = false,
        locked: Boolean = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked,
        tripId: String? = null): Notification {
        val open = PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java).putExtra(OPEN_BOARD, true)
                .putExtra(OPEN_TRIP, tripId)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(context, 1,
            Intent(context, DepartureNotificationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(if (content.leaveByCountdown) R.drawable.ic_leave_notification else R.drawable.ic_departure_notification)
            .setCategory(Notification.CATEGORY_STATUS)
            .setContentTitle(content.title)
            .setContentText(content.route)
            .setContentIntent(open)
            .setDeleteIntent(stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(Color.rgb(25, 62, 48))
            .setShowWhen(content.countdownAt != null)
            .setUsesChronometer(content.countdownAt != null)
            .setChronometerCountDown(true)
            .addAction(Notification.Action.Builder(null, context.getString(R.string.notification_stop), stop).build())
        content.countdownAt?.let { builder.setWhen(it.toEpochMilli()) }
        val heading = when {
            !locked -> content.pillCountdownMinutes?.let { "$it min" } ?: "—"
            content.leaveByCountdown -> content.countdownMinutes?.let { "Partir dans $it min" } ?: "Départ automatique"
            else -> content.line + " · " + content.direction
        }
        val departureLabel = content.time?.let { if (content.leaveByCountdown) "Train de $it" else it }
        val text = SpannableStringBuilder(listOfNotNull(departureLabel, content.platform, content.status)
            .joinToString(" · "))
        if (text.isNotEmpty()) {
            text.setSpan(StyleSpan(Typeface.BOLD), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.append("\n")
        }
        text.append(content.route)
        content.message?.let { text.append("\n").append(it) }
        if (content.followingTimes.isNotEmpty()) {
            text.append("\nPuis  ").append(content.followingTimes.joinToString("  ·  "))
        }
        val compactText = if (content.leaveByCountdown)
            listOfNotNull(departureLabel, content.platform, content.status).joinToString(" · ")
            else listOfNotNull(departureLabel, content.platform, content.direction).joinToString(" · ")
        builder.setContentTitle(heading)
            .setContentText(compactText)
            .setStyle(Notification.BigTextStyle().bigText(text))
            // Samsung uses critical text as the locked capsule's subtitle; leave it for train details there.
            .setShortCriticalText(if (content.leaveByCountdown && locked) null
                else (if (locked) content.countdownMinutes else content.pillCountdownMinutes)?.let { "$it min" })
            .setShowWhen(false).setUsesChronometer(false)
            // Freshness controls timing claims, not the user's active monitoring session.
            .setRequestPromotedOngoing(true)
        return builder.build().apply {
            if (Build.MANUFACTURER.equals("samsung", ignoreCase = true) && Build.VERSION.SDK_INT == 37) {
                addSamsungNowBarView(this, content, ambient)
            }
        }
    }

    internal fun addSamsungNowBarView(notification: Notification, content: DepartureNotificationContent,
        ambient: Boolean = false) {
        // shortcut: private One UI 9 expanded-view field; recheck after Samsung firmware updates.
        // Keep the collapsed capsule and notification shade on Android's native rendering path.
        notification.extras.putParcelable(SAMSUNG_EXPANDED_VIEW, expandedView(content,
            notification.contentIntent, notification.actions.single().actionIntent, ambient))
    }

    private fun expandedView(content: DepartureNotificationContent, open: PendingIntent, stop: PendingIntent,
        ambient: Boolean): RemoteViews =
        RemoteViews(context.packageName, R.layout.notification_departure_large).apply {
            setTextViewText(R.id.notification_line, content.line)
            val background = color(content.lineColor, Color.rgb(214, 236, 162))
            val suppliedForeground = color(content.lineTextColor, Color.TRANSPARENT)
            val foreground = if (Color.alpha(suppliedForeground) == 255 &&
                ColorUtils.calculateContrast(suppliedForeground, background) >= 4.5) suppliedForeground
                else if (ColorUtils.calculateLuminance(background) > 0.179) Color.BLACK else Color.WHITE
            setTextColor(R.id.notification_line, if (ambient) context.getColor(R.color.notification_ambient_ink) else foreground)
            setColorStateList(R.id.notification_line, "setBackgroundTintList",
                ColorStateList.valueOf(if (ambient) Color.TRANSPARENT else background))
            setTextViewText(R.id.notification_route, content.route)
            val leaveBy = content.leaveByCountdown
            setViewVisibility(R.id.notification_train_heading, if (leaveBy) View.GONE else View.VISIBLE)
            setViewVisibility(R.id.notification_leave_heading, if (leaveBy && content.time != null) View.VISIBLE else View.GONE)
            setTextViewText(R.id.notification_leave_label, content.countdownLabel)
            setTextViewText(R.id.notification_leave_train, content.time?.let { "Train de $it" })
            val leaveTimer = content.countdownAt?.takeIf { leaveBy }
            setViewVisibility(R.id.notification_leave_countdown, if (leaveTimer != null && !ambient) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.notification_leave_minutes, if (leaveTimer != null && ambient) View.VISIBLE else View.GONE)
            setTextViewText(R.id.notification_leave_minutes, content.countdownMinutes?.let { "$it min" })
            if (leaveTimer != null && !ambient) {
                setChronometer(R.id.notification_leave_countdown,
                    SystemClock.elapsedRealtime() + leaveTimer.toEpochMilli() - System.currentTimeMillis(), "%s", true)
                setChronometerCountDown(R.id.notification_leave_countdown, true)
            }
            setTextViewText(R.id.notification_time, content.time)
            setViewVisibility(R.id.notification_time, if (content.time == null) View.GONE else View.VISIBLE)
            val timer = content.countdownAt?.takeUnless { leaveBy }
            setViewVisibility(R.id.notification_countdown, if (timer != null && !ambient) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.notification_countdown_minutes,
                if (!leaveBy && content.countdownMinutes != null && ambient) View.VISIBLE else View.GONE)
            setTextViewText(R.id.notification_countdown_minutes, content.countdownMinutes?.let { "$it min" })
            if (timer != null && !ambient) {
                setChronometer(R.id.notification_countdown,
                    SystemClock.elapsedRealtime() + timer.toEpochMilli() - System.currentTimeMillis(),
                    "Dans %s", true)
                setChronometerCountDown(R.id.notification_countdown, true)
            }
            val detail = listOfNotNull(content.platform, content.status).joinToString(" · ")
            setTextViewText(R.id.notification_detail, detail)
            setViewVisibility(R.id.notification_detail, if (detail.isBlank()) View.GONE else View.VISIBLE)
            setTextViewText(R.id.notification_message, content.message)
            setViewVisibility(R.id.notification_message, if (content.message == null) View.GONE else View.VISIBLE)
            val rowIds = listOf(R.id.notification_following_1, R.id.notification_following_2, R.id.notification_following_3)
            rowIds.forEachIndexed { index, id ->
                val row = content.following.getOrNull(index)
                val text = if (leaveBy && !ambient && row != null) {
                    SpannableStringBuilder(row).apply {
                        val countdownStart = row.indexOf("Partir dans")
                        if (countdownStart >= 0) setSpan(
                            ForegroundColorSpan(context.getColor(R.color.notification_lime)),
                            countdownStart, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                } else row
                setTextViewText(id, text)
                setViewVisibility(id, if (row == null) View.GONE else View.VISIBLE)
            }
            setViewVisibility(R.id.notification_following, if (content.following.isEmpty()) View.GONE else View.VISIBLE)
            val ink = context.getColor(if (ambient) R.color.notification_ambient_ink else R.color.notification_ink)
            val secondary = context.getColor(if (ambient) R.color.notification_ambient_secondary else R.color.notification_secondary)
            listOf(R.id.notification_time, R.id.notification_countdown_minutes, R.id.notification_stop,
                R.id.notification_leave_minutes, R.id.notification_leave_train).forEach {
                setTextColor(it, ink)
            }
            (rowIds + listOf(R.id.notification_route, R.id.notification_detail, R.id.notification_message,
                R.id.notification_leave_label)).forEach {
                setTextColor(it, secondary)
            }
            // Samsung owns the card's material and corners, including its AOD surface.
            setColorStateList(R.id.notification_stop, "setBackgroundTintList",
                ColorStateList.valueOf(if (ambient) Color.TRANSPARENT else context.getColor(R.color.notification_action_surface)))
            setContentDescription(R.id.notification_time, content.time?.let { "Départ à " + it } ?: content.message)
            setOnClickPendingIntent(R.id.notification_content, open)
            setOnClickPendingIntent(R.id.notification_stop, stop)
        }

    private fun color(hex: String, fallback: Int): Int =
        hex.removePrefix("#").takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }
            ?.let { ("#" + it).toColorInt() } ?: fallback
}
