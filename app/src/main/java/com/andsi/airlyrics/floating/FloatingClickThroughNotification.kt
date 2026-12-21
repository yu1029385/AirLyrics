package com.andsi.airlyrics.floating

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.andsi.airlyrics.R
import com.andsi.airlyrics.design.theme.ThemeAccentPalettes
import com.andsi.airlyrics.settings.store.ThemeSettingsStore

/**
 * The notification shown while click-through was switched on from the quick toolbar. With
 * click-through on the lyrics ignore every touch, so this is the way back: tapping it, or its
 * button, turns click-through off, and it disappears as soon as click-through is off.
 */
internal object FloatingClickThroughNotification {
    const val NOTIFICATION_ID = 2

    private const val CHANNEL_ID = "floating_click_through"
    private const val CHANNEL_NAME = "Floating Lyrics click-through"
    private const val TURN_OFF_REQUEST_CODE = 1003

    /** True when a notification posted now would really be shown to the user. */
    fun canPost(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL_ID)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun show(context: Context) {
        ensureChannel(context)
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, create(context))
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    private fun create(context: Context): Notification {
        val accentColor = ThemeAccentPalettes.resolve(
            accent = ThemeSettingsStore.getAccent(context),
            isDark = ThemeSettingsStore.isDark(context)
        ).accent
        val turnOff = PendingIntent.getService(
            context,
            TURN_OFF_REQUEST_CODE,
            FloatingServiceCommand.ClickThroughOff.toIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle(context.getString(R.string.ui_click_through_notification_title))
            .setContentText(context.getString(R.string.ui_click_through_notification_text))
            .setSmallIcon(R.drawable.ic_air_notification)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setColor(accentColor)
            .setColorized(false)
            .setContentIntent(turnOff)
            .addAction(
                NotificationCompat.Action.Builder(
                    R.drawable.ic_air_open_with,
                    context.getText(R.string.ui_turn_off_click_through),
                    turnOff
                ).build()
            )
            .build()
    }

    private fun ensureChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
