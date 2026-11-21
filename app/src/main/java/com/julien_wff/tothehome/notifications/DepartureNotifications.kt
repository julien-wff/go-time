package com.julien_wff.tothehome.notifications

import android.app.Notification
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
import android.graphics.Typeface
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.toColorInt
import androidx.core.graphics.ColorUtils
import com.julien_wff.tothehome.MainActivity
import com.julien_wff.tothehome.R

class DepartureNotifications(private val context: Context) {
    companion object {
        const val CHANNEL_ID = "departure_monitoring"
        const val NOTIFICATION_ID = 1001
        internal const val SAMSUNG_EXPANDED_VIEW = "android.ongoingActivityNoti.nowbarExpandRemoteView"
        const val OPEN_BOARD = "open_departure_board"
        const val ACTION_STOP = "com.julien_wff.tothehome.STOP_MONITORING"
    }

    fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Suivi des départs", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Prochains départs et compte à rebours du trajet suivi"
            setSound(null, null)
            enableVibration(false)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun build(content: DepartureNotificationContent): Notification {
        val open = PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java).putExtra(OPEN_BOARD, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(context, 1,
            Intent(context, DepartureNotificationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_departure_notification)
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
        // Samsung's Now Bar uses the title, while its status chip uses shortCriticalText.
        // A minute boundary changes the projection, so both surfaces advance without
        // duplicating the system header chronometer or updating the notification each second.
        val heading = content.countdownMinutes?.let { content.line + " · " + content.direction }
            ?: content.title
        val text = SpannableStringBuilder(listOfNotNull(content.time, content.platform, content.status)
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
        builder.setContentTitle(heading)
            .setContentText(listOfNotNull(content.time, content.platform, content.direction).joinToString(" · "))
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setShortCriticalText(content.countdownMinutes?.let { "$it min" })
            .setShowWhen(false).setUsesChronometer(false)
            .setRequestPromotedOngoing(content.countdownAt != null)
        return builder.build().apply {
            if (Build.MANUFACTURER.equals("samsung", ignoreCase = true) && Build.VERSION.SDK_INT == 37) {
                addSamsungNowBarView(this, content)
            }
        }
    }

    internal fun addSamsungNowBarView(notification: Notification, content: DepartureNotificationContent) {
        if (content.countdownAt == null) return
        // shortcut: private One UI 9 expanded-view field; recheck after Samsung firmware updates.
        // Keep the collapsed capsule and notification shade on Android's native rendering path.
        notification.extras.putParcelable(SAMSUNG_EXPANDED_VIEW, expandedView(content,
            notification.contentIntent, notification.actions.single().actionIntent))
    }

    private fun expandedView(content: DepartureNotificationContent, open: PendingIntent, stop: PendingIntent): RemoteViews =
        RemoteViews(context.packageName, R.layout.notification_departure_large).apply {
            setTextViewText(R.id.notification_line, content.line)
            val background = color(content.lineColor, Color.rgb(214, 236, 162))
            val suppliedForeground = color(content.lineTextColor, Color.TRANSPARENT)
            val foreground = if (Color.alpha(suppliedForeground) == 255 &&
                ColorUtils.calculateContrast(suppliedForeground, background) >= 4.5) suppliedForeground
                else if (ColorUtils.calculateLuminance(background) > 0.179) Color.BLACK else Color.WHITE
            setTextColor(R.id.notification_line, foreground)
            setColorStateList(R.id.notification_line, "setBackgroundTintList", ColorStateList.valueOf(background))
            setTextViewText(R.id.notification_route, content.route)
            setTextViewText(R.id.notification_time, content.time ?: "-")
            val timer = content.countdownAt
            setViewVisibility(R.id.notification_countdown, if (timer != null) View.VISIBLE else View.GONE)
            if (timer != null) {
                setChronometer(R.id.notification_countdown,
                    SystemClock.elapsedRealtime() + timer.toEpochMilli() - System.currentTimeMillis(), "Dans %s", true)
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
                setTextViewText(id, row)
                setViewVisibility(id, if (row == null) View.GONE else View.VISIBLE)
            }
            setContentDescription(R.id.notification_time, content.time?.let { "Départ à " + it } ?: content.message)
            setOnClickPendingIntent(R.id.notification_content, open)
            setOnClickPendingIntent(R.id.notification_stop, stop)
        }

    private fun color(hex: String, fallback: Int): Int =
        hex.removePrefix("#").takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }
            ?.let { ("#" + it).toColorInt() } ?: fallback
}
