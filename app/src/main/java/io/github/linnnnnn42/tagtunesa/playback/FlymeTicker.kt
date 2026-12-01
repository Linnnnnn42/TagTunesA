package io.github.linnnnnn42.tagtunesa.playback

import android.app.Notification
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList

/**
 * Meizu Flyme's status bar lyrics: Flyme shows a notification's ticker text in the status bar,
 * and keeps it there, when the notification carries two flags of its own. AOSP has no such
 * flags, so they are looked up by reflection, falling back to their known values on Meizu
 * devices (the lookup can be blocked by the hidden API rules).
 */
object FlymeTicker {
    private const val ALWAYS_SHOW_TICKER = 0x01000000
    private const val ONLY_UPDATE_TICKER = 0x02000000

    /** Both flags, or null where Flyme's status bar lyrics are not available. */
    private val flags: Int? by lazy {
        runCatching {
            Notification::class.java.getField("FLAG_ALWAYS_SHOW_TICKER").getInt(null) or
                Notification::class.java.getField("FLAG_ONLY_UPDATE_TICKER").getInt(null)
        }.getOrNull() ?: if (isMeizu()) ALWAYS_SHOW_TICKER or ONLY_UPDATE_TICKER else null
    }

    private fun isMeizu() = listOf(Build.MANUFACTURER, Build.BRAND).any { it?.trim().equals("meizu", ignoreCase = true) }

    val isSupported: Boolean get() = flags != null

    /** Puts [text] in the status bar through [notification]; null leaves the notification alone. */
    fun show(notification: Notification, text: String?) {
        val flags = flags ?: return
        if (text.isNullOrBlank()) return
        notification.tickerText = text
        notification.flags = notification.flags or flags
        notification.extras.putBoolean("ticker_icon_switch", false)
    }
}

/**
 * Wraps the media notification so Flyme shows the current lyric line ([lyric]) in the status
 * bar. The lyric has to ride on the media notification itself: Flyme ignores it on a separate
 * one. Call [MediaSessionService.triggerNotificationUpdate] when the line changes.
 */
@OptIn(UnstableApi::class)
class LyricTickerNotificationProvider(
    private val base: MediaNotification.Provider,
    private val lyric: () -> String?,
) : MediaNotification.Provider {
    override fun createNotification(
        mediaSession: MediaSession,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification = base.createNotification(mediaSession, mediaButtonPreferences, actionFactory) {
        // The artwork loaded later: that notification needs the lyric too.
        onNotificationChangedCallback.onNotificationChanged(it.withLyric())
    }.withLyric()

    override fun handleCustomCommand(session: MediaSession, action: String, extras: android.os.Bundle): Boolean =
        base.handleCustomCommand(session, action, extras)

    private fun MediaNotification.withLyric(): MediaNotification = apply { FlymeTicker.show(notification, lyric()) }
}
