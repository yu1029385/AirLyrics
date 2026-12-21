package com.andsi.airlyrics.floating

import android.content.Intent
import android.provider.Settings
import com.andsi.airlyrics.R
import com.andsi.airlyrics.core.model.AppEntryExtras
import com.andsi.airlyrics.core.model.FloatingLyricsTextSize
import com.andsi.airlyrics.media.toSongIdentity
import com.andsi.airlyrics.settings.store.FloatingLyricsStyleStore
import com.andsi.airlyrics.settings.store.LyricsOffsetStore

/**
 * Buttons of the on-screen quick toolbar. Each one writes the same settings the app's own controls
 * write, then refreshes the live window, so the app and the toolbar always agree.
 */
internal fun FloatingLyricsService.createQuickActions(): FloatingQuickActions = object : FloatingQuickActions {
    private val service = this@createQuickActions

    override fun changeTextSize(direction: Int) {
        val style = FloatingLyricsStyleStore.getStyle(service)
        val next = FloatingLyricsTextSize.normalize(style.textSizeSp + FloatingQuickAdjust.TEXT_STEP_SP * direction)
        if (next == style.textSizeSp) return
        FloatingLyricsStyleStore.setTextSize(service, next)
        windowController.applyStyle()
    }

    override fun changeBackground(direction: Int) {
        val style = FloatingLyricsStyleStore.getStyle(service)
        val level = FloatingQuickAdjust.backgroundLevel(style.backgroundEnabled, style.backgroundAlpha)
        val next = (level + direction).coerceIn(0, FloatingQuickAdjust.BACKGROUND_STEPS)
        if (next == level) return
        if (next == 0) {
            FloatingLyricsStyleStore.setBackgroundEnabled(service, false)
        } else {
            FloatingLyricsStyleStore.setBackgroundAlpha(service, FloatingQuickAdjust.backgroundAlpha(next))
            FloatingLyricsStyleStore.setBackgroundEnabled(service, true)
        }
        windowController.applyStyle()
    }

    override fun changeOffset(direction: Int): Long {
        if (currentMedia.isEmpty) return 0L
        val song = currentMedia.toSongIdentity()
        val current = LyricsOffsetStore.getOffsetMs(service, song)
        val next = LyricsOffsetStore.setOffsetMs(service, song, current + FloatingQuickAdjust.OFFSET_STEP_MS * direction)
        applyLyricsOffset(next)
        return next
    }

    override fun openFloatingSettings() {
        val intent = service.packageManager.getLaunchIntentForPackage(service.packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        intent.putExtra(AppEntryExtras.OPEN_FLOATING_PAGE, true)
        runCatching { service.startActivity(intent) }
    }

    override fun canEnableClickThrough(): Boolean = FloatingClickThroughNotification.canPost(service)

    override fun enableClickThrough() {
        // Without a notification there would be no way back from a window that ignores every touch.
        if (!FloatingClickThroughNotification.canPost(service)) {
            service.showQuickFeedback(R.string.ui_click_through_needs_notifications)
            openNotificationSettings()
            return
        }
        service.clickThroughFromToolbar = true
        if (!service.setClickThrough(true)) service.clickThroughFromToolbar = false
    }

    /** A toast alone is easy to miss, and some systems hide it, so take the user to the switch itself. */
    private fun openNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, service.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { service.startActivity(intent) }
    }

    override fun currentOffsetMs(): Long =
        if (currentMedia.isEmpty) 0L else LyricsOffsetStore.getOffsetMs(service, currentMedia.toSongIdentity())
}
